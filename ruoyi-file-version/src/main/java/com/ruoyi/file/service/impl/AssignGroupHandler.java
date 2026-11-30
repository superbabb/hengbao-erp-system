package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileReqFlowService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 派发到组处理器：审核派发、自助式组自动开线与到组通知。 */
@Slf4j
@Component
public class AssignGroupHandler
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

    /** 组合派发：读组合与成员 */
    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    /** 站内通知：工序提交后提醒本组派发人员 */
    @Autowired
    private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

    @Autowired
    private AssignSupport support;

    /** 版本升级：工业化组作废旧任务、系统组收口该表工序 */
    @Autowired
    private AssignTerminateHandler assignTerminateHandler;

    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    /** 工业化组的两条支线：作废旧任务时两条都要查 */
    private static final java.util.List<String> INDUSTRIAL_LINES = java.util.Arrays.asList(
            DevLineEnum.INDUSTRIAL_DEV.getCode(), DevLineEnum.INDUSTRIAL_TEST.getCode());

    /* ================================================================
       第 1 层：审核派发到组
       ================================================================ */

    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark,
                                     List<String> requirementList)
    {
        return assignToGroupInternal(fileId, groupCodes, remark, requirementList);
    }

    /**
     * 「派发到组」的实现：把需求派到数据组 / 系统组 / 工业化组。
     */
    private AjaxResult assignToGroupInternal(String fileId, List<String> groupCodes, String remark,
                                             List<String> requirementList)
    {
        log.info("[AssignSvc] assignToGroupInternal 入口 fileId={} groupCodes={} remark={} 用户={}",
                fileId, groupCodes, remark, support.curUserBrief());
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        if (groupCodes == null || groupCodes.isEmpty())
        {
            return AjaxResult.error("请至少选择一个派发去向（数据组 / 系统组 / 工业化组）");
        }

        // 1. 组编码去重
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(groupCodes));

        // 2. 逐条校验：组编码合法且为顶层组；任一条不合法则整个请求失败
        List<DevGroupEnum> groups = new ArrayList<>();
        for (String groupCode : distinct)
        {
            DevGroupEnum group = DevGroupEnum.of(groupCode);
            if (group == null)
            {
                return AjaxResult.error("无效的开发组：" + groupCode);
            }
            if (!group.isTop())
            {
                return AjaxResult.error("「" + group.getLabel() + "」不是可派发的去向，"
                        + "审核只能派到数据组 / 系统组 / 工业化组");
            }
            groups.add(group);
        }

        // 3. 需求校验
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持派发");
        }

        /*
         * 有组合的表不写工业化组记录：工业化线由组合承载，派的是组合。
         * 剔除后没有任何组可派时必须报错，不能只推状态就返回成功：
         * 那样表会变成 50 状态、零派发记录，审核中心与待分派都查不到，
         * 也无法再走后续流程。
         */
        if (sysReqComboMapper.countCombosByFile(fileId) > 0)
        {
            groups.removeIf(g -> g == DevGroupEnum.INDUSTRIAL);
            if (groups.isEmpty())
            {
                return AjaxResult.error("该需求属于组合，工业化组需按组合派发，本次没有可派组合");
            }
        }

        String versionId = support.currentVersionId(fileId);

        // 4. 同一组 + 同一版本不可重复派发；已关闭的照样拦 —— 关闭就是这条线路的终点
        for (DevGroupEnum group : groups)
        {
            FileAssign existing = support.findGroupAssign(fileId, versionId, group.getCode());
            if (existing == null)
            {
                continue;
            }
            if ("1".equals(existing.getCloseFlag()))
            {
                String who = StringUtils.isEmpty(existing.getCloseByName())
                        ? "" : "，" + existing.getCloseByName() + " 于 "
                                + (existing.getCloseTime() == null ? ""
                                        : DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD_HH_MM_SS,
                                                existing.getCloseTime()));
                return AjaxResult.error("「" + group.getLabel() + "」已关闭该需求的派发" + who
                        + "，该线路已结束，如需重新开工请走「临时派单」");
            }
            return AjaxResult.error("该需求已派发到「" + group.getLabel() + "」，请勿重复派发");
        }

        /*
         * 版本升级处置。先只读校验状态，再按组清理旧任务：
         *   工业化组：一表一任务，强制作废旧任务（新任务由派人时新建）；
         *   系统组：一项目一任务覆盖多表，只收口该表工序，不动任务与其他表。
         * 只遍历本次 groups，所以只影响本轮被派发的组。
         */
        String currentStatus = fileReqFlowService.getStatus(fileId);
        if (ReqStatusEnum.FINISHED.getCode().equals(currentStatus))
        {
            return AjaxResult.error("该需求开发已全部完成，如需重新开启线路请走「临时派单」");
        }
        boolean fromArchived = ReqStatusEnum.ARCHIVED.getCode().equals(currentStatus);
        if (!fromArchived && !ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，不可派发（仅「已归档」或「开发中」可派发）");
        }

        List<String> upgradeNotes = new ArrayList<>();
        for (DevGroupEnum group : groups)
        {
            if (group == DevGroupEnum.INDUSTRIAL)
            {
                AjaxResult r = forceCloseIndustrialTasks(fileId, upgradeNotes);
                if (!support.isSuccess(r))
                {
                    support.markRollbackOnly();
                    return r;
                }
            }
            else if (group == DevGroupEnum.SYSTEM)
            {
                closeSystemProcesses(fileId, fileManage.getFileName(), upgradeNotes);
            }
        }

        // 5. 状态处理：40 已归档 → 50 开发中；已是 50 保持不动
        if (fromArchived)
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ASSIGN, remark);
            if (!support.isSuccess(flowResult))
            {
                return flowResult;
            }
        }

        // 6. 逐条写入组级派发记录
        List<String> assignedLabels = new ArrayList<>();
        for (DevGroupEnum group : groups)
        {
            FileAssign assign = new FileAssign();
            assign.setAssignId(String.valueOf(IdUtil.getSnowflake().nextId()));
            assign.setFileId(fileId);
            // 组级记录不写 line_type：工业化组一条组级记录对应两条支线，
            // 支线到派人时才确定。
            assign.setLineType(null);
            assign.setGroupCode(group.getCode());
            assign.setVersionId(versionId);
            assign.setAssignLevel(AssignSupport.LEVEL_GROUP);
            // 组级派发无上级记录
            assign.setParentAssignId(null);
            assign.setAssignBy(SecurityUtils.getUsername());
            assign.setAssignByName(support.currentNickName());
            assign.setAssignTime(DateUtils.getNowDate());
            assign.setAssignRemark(remark);
            assign.setCreateBy(SecurityUtils.getUsername());
            fileAssignMapper.insertFileAssign(assign);

            // 自助式的组（数据组）：派到组即开工，当场建线与过程
            if (!group.requiresStaff())
            {
                autoOpenLine(fileId, versionId, group, assign, remark);
            }

            assignedLabels.add(group.getLabel());
        }

        /*
         * 开发需求列表：只有派到系统组时才保存（任务书只给系统线）。
         * 整表覆盖：同一张需求表再次派发时以本次为准。
         */
        if (groups.contains(DevGroupEnum.SYSTEM) && requirementList != null && !requirementList.isEmpty())
        {
            fileRequirementItemMapper.deleteByFileId(fileId);
            java.util.List<com.ruoyi.file.domain.FileRequirementItem> items = new java.util.ArrayList<>();
            int seq = 0;
            for (String s : requirementList)
            {
                if (s == null || s.trim().isEmpty())
                {
                    continue;
                }
                seq++;
                com.ruoyi.file.domain.FileRequirementItem it = new com.ruoyi.file.domain.FileRequirementItem();
                it.setRequirementId(String.valueOf(IdUtil.getSnowflake().nextId()));
                it.setFileId(fileId);
                it.setSeqNo(seq);
                it.setContent(s.trim());
                it.setCreateBy(SecurityUtils.getUsername());
                it.setCreateTime(DateUtils.getNowDate());
                items.add(it);
            }
            if (!items.isEmpty())
            {
                fileRequirementItemMapper.batchInsert(items);
                log.info("[AssignSvc] 已保存开发需求列表：fileId={} {} 条", fileId, items.size());
            }
        }

        notifyAssignNewQuietly(groupCodes, fileId, fileManage.getFileName());
        String msg = "已派发到「" + String.join("」「", assignedLabels) + "」";
        if (!upgradeNotes.isEmpty())
        {
            msg += "；" + String.join("；", upgradeNotes);
        }
        return AjaxResult.success(msg);
    }

    /**
     * 版本升级：把该表在工业化组的旧版本未结单任务全部强制作废。
     * <p>
     * 工业化组有开发 / 测试两条支线，两条都要查。已结单的忽略（幂等）。
     *
     * @param fileId       需求表 ID
     * @param upgradeNotes 收集提示文案
     * @return 失败时返回错误（调用方回滚）
     */
    private AjaxResult forceCloseIndustrialTasks(String fileId, List<String> upgradeNotes)
    {
        int closed = 0;
        for (String lineCode : INDUSTRIAL_LINES)
        {
            List<com.ruoyi.file.domain.SysDevTask> opens =
                    sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineCode);
            if (opens == null || opens.isEmpty())
            {
                continue;
            }
            for (com.ruoyi.file.domain.SysDevTask t : opens)
            {
                AjaxResult r = assignTerminateHandler.forceEndLineOfTask(t, "需求表已升版");
                if (!support.isSuccess(r))
                {
                    return r;
                }
                closed++;
                upgradeNotes.add("已作废旧任务「" + t.getTaskNo() + "」");
            }
        }
        if (closed > 0)
        {
            log.info("[AssignSvc] 版本升级：工业化组作废旧任务 {} 个（fileId={}）", closed, fileId);
        }
        return AjaxResult.success();
    }

    /**
     * 版本升级：系统组只收口该表的工序，不动任务与其他表。
     * <p>
     * 待验收（'1'）置为已通过（'2'）：活已经干完，只是任务被其他表拖着。
     * 未开始（'0'）置为作废（'9'）：已升版，旧版的活不再需要做。
     * 任务仍停在 20，由派发人员正常推进，不调收口链。
     *
     * @param fileId       需求表 ID
     * @param fileName     需求表名（提示用）
     * @param upgradeNotes 收集提示文案
     */
    private void closeSystemProcesses(String fileId, String fileName, List<String> upgradeNotes)
    {
        List<com.ruoyi.file.domain.SysDevTask> opens =
                sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, DevLineEnum.SYSTEM.getCode());
        if (opens == null || opens.isEmpty())
        {
            return;
        }
        for (com.ruoyi.file.domain.SysDevTask t : opens)
        {
            int passed = fileDevProcessMapper.passPendingByFileAndTask(t.getTaskId(), fileId,
                    AssignSupport.VERSION_AUTO_VERIFY_BY,
                    AssignSupport.VERSION_AUTO_VERIFY_NAME,
                    AssignSupport.VERSION_PASS_MARK);
            int voided = fileDevProcessMapper.voidUnstartedByFileAndTask(t.getTaskId(), fileId,
                    AssignSupport.VERSION_VOID_MARK);
            if (passed > 0 || voided > 0)
            {
                upgradeNotes.add("现行任务「" + t.getTaskNo() + "」中的《" + fileName + "》表已更新");
                log.info("[AssignSvc] 版本升级：系统组任务 {} 收口表 {}（通过 {} 道，作废 {} 道）",
                        t.getTaskNo(), fileId, passed, voided);
            }
        }
    }

    /**
     * 需求落到本组后提醒该组派发人员。通知属于附加能力，异常不能影响派发结果。
     *
     * @param groupCodes 派发去向的组编码
     * @param fileId     需求表ID
     * @param fileName   需求表名称
     */
    private void notifyAssignNewQuietly(List<String> groupCodes, String fileId, String fileName)
    {
        try
        {
            sysUserNoticeService.notifyAssignNew(groupCodes, fileId, fileName);
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 到组通知写入失败 fileId={}", fileId, e);
        }
    }

    /**
     * 为自助式的组（数据组）自动开线。
     * <p>
     * 建的线与过程不指定人（{@code dev_user_id} 为空），组内成员均可认领完成，不经验收。
     */
    void autoOpenLine(String fileId, String versionId, DevGroupEnum group,
                              FileAssign groupAssign, String remark)
    {
        for (DevLineEnum line : group.lines())
        {
            String assignId = String.valueOf(IdUtil.getSnowflake().nextId());
            FileAssign staffAssign = new FileAssign();
            staffAssign.setAssignId(assignId);
            staffAssign.setFileId(fileId);
            staffAssign.setLineType(line.getCode());
            staffAssign.setGroupCode(group.getCode());
            staffAssign.setVersionId(versionId);
            staffAssign.setAssignLevel(AssignSupport.LEVEL_STAFF);
            staffAssign.setParentAssignId(groupAssign.getAssignId());
            staffAssign.setAssignBy(SecurityUtils.getUsername());
            staffAssign.setAssignByName(support.currentNickName());
            staffAssign.setAssignTime(DateUtils.getNowDate());
            staffAssign.setAssignRemark(remark);
            staffAssign.setCreateBy(SecurityUtils.getUsername());
            fileAssignMapper.insertFileAssign(staffAssign);

            List<FileDevProcess> processes = new ArrayList<>();
            int seq = 1;
            for (DevLineEnum.ProcessDef def : line.getProcesses())
            {
                FileDevProcess process = new FileDevProcess();
                process.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
                process.setFileId(fileId);
                process.setAssignId(assignId);
                process.setLineType(line.getCode());
                process.setProcessCode(def.getCode());
                process.setProcessName(def.getName());
                process.setSeqNo(seq++);
                process.setNeedAttach(def.isNeedAttach() ? "1" : "0");
                process.setStatus(AssignSupport.PROCESS_NOT_STARTED);
                // 不指定人：组内任何成员都能认领完成
                process.setDevUserId(null);
                process.setDevUserName(null);
                process.setCreateBy(SecurityUtils.getUsername());
                processes.add(process);
            }
            fileDevProcessMapper.batchInsertFileDevProcess(processes);
        }
    }
}
