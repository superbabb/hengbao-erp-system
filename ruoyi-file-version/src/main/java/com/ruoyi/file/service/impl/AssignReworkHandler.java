package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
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
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 返工处理器：换人、线级返工、任务级返工与逐工序返工。 */
@Slf4j
@Component
public class AssignReworkHandler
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
    private SysUserMapper sysUserMapper;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /** 工序验收完后推进所属任务状态 */
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 返工时旧工序的归档表 */
    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessHistMapper fileDevProcessHistMapper;

    /** 工业化单与任务绑定：返工要记到单日志上 */
    @Autowired
    private com.ruoyi.file.mapper.SysIndProdTaskMapper sysIndProdTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysIndParamMapper sysIndParamMapper;

    @Autowired
    private AssignSupport support;

    /* ================================================================
       更换开发人员
       ================================================================ */

    /**
     * 更换一条线上的人员：原地更新派发记录，并把未开始的过程改派给新人。
     * <p>
     * 派发记录与过程记录都保留，已提交 / 已完成的过程仍记在原人员名下。
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reassignStaff(String assignId, Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reassignStaff 更换开发人员 开始 =====");
        log.info("[AssignSvc] 入参 assignId={} newDevUserId={} remark={}", assignId, newDevUserId, remark);
        log.info("[AssignSvc] 当前用户：{}", support.curUserBrief());

        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录ID不能为空");
        }
        if (newDevUserId == null)
        {
            return AjaxResult.error("请选择新的开发人员");
        }

        // 1. 记录存在，且必须是「一条线」（人员级）
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            return AjaxResult.error("派发记录不存在");
        }
        if (!AssignSupport.LEVEL_STAFF.equals(assign.getAssignLevel()))
        {
            return AjaxResult.error("只有人员级派发记录（一条线）才能更换开发人员");
        }
        if (assign.getDevUserId() == null)
        {
            return AjaxResult.error("该条线没有指定开发人员（自助式），无需更换");
        }
        if (assign.getDevUserId().equals(newDevUserId))
        {
            return AjaxResult.error("新人员与当前人员是同一个人，无需更换");
        }
        log.info("[AssignSvc]   该线：fileId={} group={} line={} 当前人={}(id={})",
                assign.getFileId(), assign.getGroupCode(), assign.getLineType(),
                assign.getDevUserNickName(), assign.getDevUserId());

        // 2. 所属组 + 权限（只能换本组的线）
        DevGroupEnum group = DevGroupEnum.of(assign.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("该派发记录的组无效：" + assign.getGroupCode());
        }
        AjaxResult permCheck = support.checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 3. 已被上级验收的线不能再换人
        if (assign.getUpperVerifyTime() != null)
        {
            return AjaxResult.error("该条线已由「" + assign.getUpperVerifyName()
                    + "」验收过，不能再更换人员");
        }

        // 4. 主线必须还在开发中（60 已完成说明这条线整个结束了，换人没有意义）
        String currentStatus = fileReqFlowService.getStatus(assign.getFileId());
        if (!ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，仅「开发中」可更换开发人员");
        }

        // 5. 得还有没开工的过程，换人才有意义
        List<FileDevProcess> processes = fileDevProcessMapper.selectByAssignId(assignId);
        int unstarted = 0;
        for (FileDevProcess p : processes)
        {
            if (AssignSupport.PROCESS_NOT_STARTED.equals(p.getStatus()))
            {
                unstarted++;
            }
        }
        if (unstarted == 0)
        {
            return AjaxResult.error("该条线已没有未开始的过程（全部已提交或已完成），无需更换人员");
        }
        log.info("[AssignSvc]   该线过程 {} 个，其中未开始 {} 个（将改派给新人）", processes.size(), unstarted);

        // 6. 新人必须存在、启用
        SysUser newDev = sysUserMapper.selectUserById(newDevUserId);
        if (newDev == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(newDev.getStatus()))
        {
            return AjaxResult.error("开发人员「" + newDev.getNickName() + "」已停用，无法派发");
        }

        // 6.1 非管理员只能换成本组成员
        String memberRole = group.getMemberRole();
        if (memberRole != null && !SecurityUtils.isAdmin())
        {
            List<SysUser> members = fileAssignMapper.selectUsersByRoleKey(memberRole);
            boolean inGroup = false;
            if (members != null)
            {
                for (SysUser u : members)
                {
                    if (u != null && newDevUserId.equals(u.getUserId()))
                    {
                        inGroup = true;
                        break;
                    }
                }
            }
            if (!inGroup)
            {
                return AjaxResult.error("「" + newDev.getNickName() + "」不是「"
                        + group.getLabel() + "」的成员，无法派发");
            }
        }

        // 7. 换人：先改派发记录（乐观锁），再把未开始的过程转过去
        int rows = fileAssignMapper.updateStaffAssignee(assignId, assign.getDevUserId(),
                newDev.getUserId(), newDev.getUserName(), newDev.getNickName());
        if (rows == 0)
        {
            return AjaxResult.error("更换失败，该条线的人员已被改动，请刷新后重试");
        }
        int moved = fileDevProcessMapper.reassignUnstartedProcesses(assignId,
                newDev.getUserId(), newDev.getUserName());
        log.info("[AssignSvc]   已更换：{} → {}，改派未开始过程 {} 个",
                assign.getDevUserNickName(), newDev.getNickName(), moved);

        // 8. 写业务日志（需求时间线）
        FileManage fileManage = fileManageMapper.selectFileManageById(assign.getFileId());
        if (fileManage != null)
        {
            String oldName = StringUtils.isEmpty(assign.getDevUserNickName())
                    ? assign.getDevUserName() : assign.getDevUserNickName();
            String desc = "更换开发人员：「" + DevLineEnum.labelOf(assign.getLineType()) + "」"
                    + oldName + " → " + newDev.getNickName()
                    + "（改派未开始过程 " + moved + " 个；已提交/已完成的过程仍记在原人员名下）"
                    + (StringUtils.isEmpty(remark) ? "" : "；说明：" + remark);
            fileOperLogService.insertFileOperLog(fileManage, "reassign_staff",
                    assign.getVersionId(), null, desc, currentStatus, currentStatus);
        }
        else
        {
            log.warn("[AssignSvc]   取不到需求信息，本次更换未写业务日志：fileId={}", assign.getFileId());
        }

        return AjaxResult.success("已更换为「" + newDev.getNickName() + "」，未开始的 "
                + moved + " 个过程已转给他");
    }

    /* ================================================================
       临时派单（返工）
       ================================================================ */

    /**
     * 临时派单：把一条已跑完的线从指定过程起重开一轮。
     * <p>
     * 只适用于需要派人的线（系统组 / 工业化组）。
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reworkLine(String assignId, String fromProcessId, Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reworkLine 临时派单（返工）开始 =====");
        log.info("[AssignSvc] 入参 assignId={} fromProcessId={} newDevUserId={} remark={}",
                assignId, fromProcessId, newDevUserId, remark);
        log.info("[AssignSvc] 当前用户：{}", support.curUserBrief());

        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录ID不能为空");
        }

        // 1. 原线存在、是「一条线」（人员级或返工级）
        FileAssign origin = fileAssignMapper.selectFileAssignById(assignId);
        if (origin == null)
        {
            return AjaxResult.error("派发记录不存在");
        }
        if (!AssignSupport.LEVEL_STAFF.equals(origin.getAssignLevel()) && !AssignSupport.LEVEL_REWORK.equals(origin.getAssignLevel()))
        {
            return AjaxResult.error("只有人员级派发记录（一条线）才能返工");
        }

        // 2. 组 + 权限 + 数据组排除
        DevGroupEnum group = DevGroupEnum.of(origin.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("该派发记录的组无效：" + origin.getGroupCode());
        }
        if (!group.requiresStaff())
        {
            return AjaxResult.error("「" + group.getLabel() + "」是自助式线（派到组即开工、完成即结束），没有返工机制");
        }
        AjaxResult permCheck = support.checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 3. 主线必须是 50 或 60（60 时下面要拉回 50）
        String currentStatus = fileReqFlowService.getStatus(origin.getFileId());
        boolean finished = ReqStatusEnum.FINISHED.getCode().equals(currentStatus);
        if (!finished && !ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，仅「开发中」或「已完成」可返工");
        }

        // 4. 这条线必须已经跑完 —— 没跑完的直接往下做，不需要返工
        List<FileDevProcess> oldProcesses = fileDevProcessMapper.selectByAssignId(assignId);
        if (oldProcesses == null || oldProcesses.isEmpty())
        {
            return AjaxResult.error("该条线没有过程记录，无法返工");
        }
        int unfinished = 0;
        for (FileDevProcess p : oldProcesses)
        {
            if (!AssignSupport.PROCESS_FINISHED.equals(p.getStatus()))
            {
                unfinished++;
            }
        }
        if (unfinished > 0)
        {
            return AjaxResult.error("该条线还有 " + unfinished + " 个过程未完成（或待验收），"
                    + "直接往下做即可，无需返工");
        }

        // 5. 返工点：不传就从第一个过程整条重做
        int fromIndex = 0;
        if (!StringUtils.isEmpty(fromProcessId))
        {
            boolean found = false;
            for (int i = 0; i < oldProcesses.size(); i++)
            {
                if (fromProcessId.equals(oldProcesses.get(i).getProcessId()))
                {
                    fromIndex = i;
                    found = true;
                    break;
                }
            }
            if (!found)
            {
                return AjaxResult.error("返工点不在该条线的过程清单里，请刷新后重试");
            }
        }
        FileDevProcess fromProcess = oldProcesses.get(fromIndex);
        log.info("[AssignSvc]   返工点：{}（第 {} / {} 个过程）—— 它及之后要重做",
                fromProcess.getProcessName(), fromIndex + 1, oldProcesses.size());

        // 6. 返工后派给谁：不传时沿用原派发人员
        Long devUserId = newDevUserId == null ? origin.getDevUserId() : newDevUserId;
        if (devUserId == null)
        {
            return AjaxResult.error("请选择返工后的开发人员");
        }
        SysUser devUser = sysUserMapper.selectUserById(devUserId);
        if (devUser == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(devUser.getStatus()))
        {
            return AjaxResult.error("开发人员「" + devUser.getNickName() + "」已停用，无法派发");
        }

        // 7. 新建 rework 记录，原记录原样保留
        String batchId = String.valueOf(IdUtil.getSnowflake().nextId());
        FileAssign groupAssign = support.findGroupAssign(origin.getFileId(), origin.getVersionId(), group.getCode());
        String newAssignId = String.valueOf(IdUtil.getSnowflake().nextId());
        FileAssign rework = new FileAssign();
        rework.setAssignId(newAssignId);
        rework.setFileId(origin.getFileId());
        rework.setDevUserId(devUser.getUserId());
        rework.setDevUserName(devUser.getUserName());
        rework.setDevUserNickName(devUser.getNickName());
        rework.setLineType(origin.getLineType());
        rework.setGroupCode(group.getCode());
        rework.setVersionId(origin.getVersionId());
        rework.setAssignLevel(AssignSupport.LEVEL_REWORK);
        rework.setParentAssignId(groupAssign == null ? origin.getParentAssignId() : groupAssign.getAssignId());
        rework.setTempAssignId(batchId);
        rework.setAssignBy(SecurityUtils.getUsername());
        rework.setAssignByName(support.currentNickName());
        rework.setAssignTime(DateUtils.getNowDate());
        rework.setAssignRemark(remark);
        rework.setCreateBy(SecurityUtils.getUsername());
        fileAssignMapper.insertFileAssign(rework);

        // 8. 复制过程清单
        List<FileDevProcess> newProcesses = new ArrayList<>();
        for (int i = 0; i < oldProcesses.size(); i++)
        {
            FileDevProcess oldP = oldProcesses.get(i);
            FileDevProcess p = new FileDevProcess();
            p.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
            p.setFileId(origin.getFileId());
            p.setAssignId(newAssignId);
            p.setLineType(oldP.getLineType());
            p.setProcessCode(oldP.getProcessCode());
            p.setProcessName(oldP.getProcessName());
            p.setSeqNo(oldP.getSeqNo());
            p.setNeedAttach(oldP.getNeedAttach());
            if (i < fromIndex)
            {
                // 序号小于返工点的工序：不用重做，连同附件与开发说明一并继承
                p.setStatus(AssignSupport.PROCESS_FINISHED);
                p.setDevUserId(oldP.getDevUserId());
                p.setDevUserName(oldP.getDevUserName());
                p.setAttachPath(oldP.getAttachPath());
                p.setAttachName(oldP.getAttachName());
                p.setDevRemark(oldP.getDevRemark());
                p.setDevFinishTime(oldP.getDevFinishTime());
                p.setVerifyRemark("（返工前已完成，自动继承）");
            }
            else
            {
                // 返工点及之后：归零重做
                p.setStatus(AssignSupport.PROCESS_NOT_STARTED);
                p.setDevUserId(devUser.getUserId());
                p.setDevUserName(devUser.getUserName());
            }
            p.setCreateBy(SecurityUtils.getUsername());
            newProcesses.add(p);
        }
        fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
        log.info("[AssignSvc]   返工线已建：assignId={} 批次={} 继承 {} 个 / 重做 {} 个",
                newAssignId, batchId, fromIndex, newProcesses.size() - fromIndex);

        // 9. 主线回 50（已完成的才需要流转；还在 50 的保持原状）
        if (finished)
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(origin.getFileId(),
                    ReqActionEnum.REWORK, remark);
            if (!support.isSuccess(flowResult))
            {
                return flowResult;
            }
        }

        // 10. 写业务日志（需求时间线）
        FileManage fileManage = fileManageMapper.selectFileManageById(origin.getFileId());
        if (fileManage != null)
        {
            String desc = "临时派单（返工）：「" + DevLineEnum.labelOf(origin.getLineType()) + "」"
                    + "从「" + fromProcess.getProcessName() + "」重走，派给 " + devUser.getNickName()
                    + "（" + (newProcesses.size() - fromIndex) + " 个过程重做，"
                    + fromIndex + " 个过程继承；原记录保留）"
                    + (StringUtils.isEmpty(remark) ? "" : "；说明：" + remark);
            fileOperLogService.insertFileOperLog(fileManage, "rework",
                    origin.getVersionId(), null, desc, currentStatus,
                    finished ? ReqStatusEnum.DEVELOPING.getCode() : currentStatus);
        }

        return AjaxResult.success("已返工，已派给「" + devUser.getNickName() + "」");
    }

    /**
     * 临时派单（返工·任务级）：把一个已结单的任务整体重开。
     * <p>
     * 返工以任务为单位：任务覆盖的每张需求表一起重开 —— 从指定工序起（含）
     * 的工序就地归零并改派给新开发人员，任务回到进行中，已完成的需求表退回开发中。
     * 序号更小的工序保留原有完成结果。
     *
     * @param taskId          要返工的任务
     * @param fromProcessCode 返工点（从哪道工序开始重做）；为空则从第一道工序开始
     * @param newDevUserId    返工后派给谁；为空则沿用任务原开发人员
     * @param remark          返工说明（可选，记入时间线）
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reworkTask(Long taskId, String fromProcessCode, Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reworkTask 临时派单（返工·任务级）开始 =====");
        log.info("[AssignSvc] 入参 taskId={} fromProcessCode={} newDevUserId={} remark={}",
                taskId, fromProcessCode, newDevUserId, remark);

        if (taskId == null)
        {
            return AjaxResult.error("任务ID不能为空");
        }
        com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return AjaxResult.error("任务不存在");
        }

        // 组 + 权限 + 数据组排除
        DevGroupEnum group = DevGroupEnum.of(task.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("该任务的组无效：" + task.getGroupCode());
        }
        if (!group.requiresStaff())
        {
            return AjaxResult.error("「" + group.getLabel() + "」是自助式线（派到组即开工、完成即结束），没有返工机制");
        }
        AjaxResult permCheck = support.checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 没结单的任务直接往下做，不需要返工
        if (!"40".equals(task.getTaskStatus()))
        {
            return AjaxResult.error("该任务尚未结单，直接往下做即可，无需返工");
        }

        // 该任务下现有的工序（每张表各一道）
        List<FileDevProcess> procs = fileDevProcessMapper.selectByTaskId(taskId);
        if (procs == null || procs.isEmpty())
        {
            return AjaxResult.error("该任务没有工序记录，无法返工");
        }

        // 按工序编码归并出序号；同一编码在多张表上序号相同，取最小
        java.util.LinkedHashMap<String, Integer> seqByCode = new java.util.LinkedHashMap<>();
        for (FileDevProcess p : procs)
        {
            /*
             * 跳过序号为空的行：seq_no 在库里是 NOT NULL，这里只防脏数据。
             * 若把它当 0，fromSeq 会变成 0，归档谓词 seq_no >= 0 会把整轮扫掉，
             * 连本该保留的前序已完成工序一并归档。
             */
            if (p.getSeqNo() == null || StringUtils.isEmpty(p.getProcessCode()))
            {
                continue;
            }
            Integer s = p.getSeqNo();
            Integer old = seqByCode.get(p.getProcessCode());
            if (old == null || s < old)
            {
                seqByCode.put(p.getProcessCode(), s);
            }
        }

        // 返工点：不传就从第一道工序整条重做
        String fromCode = fromProcessCode;
        if (StringUtils.isEmpty(fromCode))
        {
            /* seqByCode 可能为空（工序行全部缺 seq_no 或 process_code），先判空避免 NoSuchElement */
            if (seqByCode.isEmpty())
            {
                return AjaxResult.error("该任务的工序记录不完整，无法返工");
            }
            fromCode = seqByCode.keySet().iterator().next();
        }
        Integer fromSeq = seqByCode.get(fromCode);
        if (fromSeq == null)
        {
            return AjaxResult.error("返工点无效，请刷新后重试");
        }

        // 返工后派给谁：不传时沿用任务原开发人员
        Long devUserId = newDevUserId == null ? task.getDevelopUserId() : newDevUserId;
        if (devUserId == null)
        {
            return AjaxResult.error("请选择返工后的开发人员");
        }
        SysUser devUser = sysUserMapper.selectUserById(devUserId);
        if (devUser == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(devUser.getStatus()))
        {
            return AjaxResult.error("开发人员「" + devUser.getNickName() + "」已停用，无法派发");
        }

        // 任务覆盖的每张需求表：60 → 50（还在开发中的保持原状）
        List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new java.util.ArrayList<>();
            if (StringUtils.isNotEmpty(task.getSourceFileId()))
            {
                fileIds.add(task.getSourceFileId());
            }
        }
        int reverted = 0;
        for (String fid : fileIds)
        {
            if (ReqStatusEnum.FINISHED.getCode().equals(fileReqFlowService.getStatus(fid)))
            {
                AjaxResult flowResult = fileReqFlowService.changeStatus(fid, ReqActionEnum.REWORK, remark);
                if (!support.isSuccess(flowResult))
                {
                    // 正常 return 不会触发回滚，显式标记，避免已改的表被提交
                    support.markRollbackOnly();
                    return flowResult;
                }
                reverted++;
            }
        }

        /*
         * 从返工点起重做：旧行整行归档，主表只重建返工点这一道。
         * 系统线只有一道 sys_dev，fromSeq 恒为 1，因此效果是
         * 「全部归档 + 每张表各重建一道」。
         */
        DevLineEnum.ProcessDef fromDef = findProcessDef(DevLineEnum.of(task.getLineType()), fromCode);
        /*
         * 工序编码必须能对上支线定义。
         * 历史脏数据里可能有 process_code 为空的行（老导入手工造的数据），
         * 拿它当返工点会重建出一条 process_code=NULL 的工序：
         * 这种行对 selectActiveProcessCodesByTask / selectFinishedCodesByTask 不可见（两个都有 is not null），
         * 却会被 countFinishedByTaskIdAndLine 数进去 → 提前结单。直接拒掉。
         */
        if (fromDef == null)
        {
            return AjaxResult.error("返工点无效，请刷新后重试");
        }
        String fromName = fromDef.getName();
        int rebuiltRows = archiveAndRebuildFromSeq(task, fromSeq, fromCode, fromName, devUser, remark);
        if (rebuiltRows < 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("工序已被其他操作改动，请刷新后重试");
        }
        if (rebuiltRows == 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("没有需要重做的工序");
        }
        int resetRows = rebuiltRows;

        // 任务回到进行中
        int reopenRows = sysDevTaskMapper.reopenTask(taskId, SecurityUtils.getUsername(),
                devUser.getUserId(), devUser.getUserName(), devUser.getNickName());
        if (reopenRows == 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("任务状态已变化，请刷新后重试");
        }

        // 业务日志（需求时间线）：逐张表记一条，保留返工记录
        String desc = "临时派单（返工）：「" + DevLineEnum.labelOf(task.getLineType()) + "」任务 "
                + task.getTaskNo() + " 从「" + fromName + "」重走，派给 " + devUser.getNickName()
                + "（" + resetRows + " 道工序重派，涉及 " + fileIds.size() + " 张表；返工前记录已归档）"
                + (StringUtils.isEmpty(remark) ? "" : "；说明：" + remark);
        for (String fid : fileIds)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, "rework", null, null, desc, null,
                        ReqStatusEnum.DEVELOPING.getCode());
            }
        }

        return AjaxResult.success("已返工，已派给「" + devUser.getNickName() + "」");
    }

    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reworkIndustrialProcess(Long taskId, String processCode,
                                              Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reworkIndustrialProcess 逐工序返工开始 ===== "
                + "taskId={} processCode={} newDevUserId={}", taskId, processCode, newDevUserId);
        if (taskId == null)
        {
            return AjaxResult.error("任务ID不能为空");
        }
        if (StringUtils.isEmpty(processCode))
        {
            return AjaxResult.error("请选择返工点（从哪道工序开始重做）");
        }
        com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return AjaxResult.error("任务不存在");
        }
        DevGroupEnum group = DevGroupEnum.of(task.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("该任务的组无效：" + task.getGroupCode());
        }
        if (DevGroupEnum.INDUSTRIAL != group)
        {
            return AjaxResult.error("逐工序返工仅用于工业化组");
        }
        AjaxResult permCheck = support.checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }
        /*
         * 状态不限：进行中 / 待结单 / 已结单都可以。
         * 这正是逐工序返工的意义 —— 某道工序不合格时立即重做，
         * 不必等整条线跑完再整体返工。
         */
        if ("10".equals(task.getTaskStatus()))
        {
            return AjaxResult.error("任务尚未派发工序，无返工点");
        }

        List<FileDevProcess> procs = fileDevProcessMapper.selectByTaskId(taskId);
        if (procs == null || procs.isEmpty())
        {
            return AjaxResult.error("该任务没有工序记录，无法返工");
        }

        // 返工点必须已完成：未开始的工序没得返
        Integer fromSeq = null;
        String fromName = processCode;
        for (FileDevProcess p : procs)
        {
            if (!processCode.equals(p.getProcessCode()))
            {
                continue;
            }
            /*
             * 返工点：已完成（'2'）或 被派发人员跳过的不适用工序（'9' + 【不适用】）。
             * 不适用也能作为返工点 —— 先结束本线、后来又发现该做，必须能重开。
             */
            boolean reworkable = AssignSupport.PROCESS_FINISHED.equals(p.getStatus())
                    || (AssignSupport.PROCESS_VOID.equals(p.getStatus()) && support.isNotApplicable(p));
            if (!reworkable)
            {
                return AjaxResult.error("只能从已完成或已跳过的工序返工；「"
                        + (StringUtils.isEmpty(p.getProcessName()) ? processCode : p.getProcessName())
                        + "」当前既未完成也未跳过");
            }
            if (p.getSeqNo() == null)
            {
                continue;
            }
            int s = p.getSeqNo();
            if (fromSeq == null || s < fromSeq)
            {
                fromSeq = s;
                fromName = StringUtils.isEmpty(p.getProcessName()) ? processCode : p.getProcessName();
            }
        }
        if (fromSeq == null)
        {
            return AjaxResult.error("返工点不在该任务的工序清单里，请刷新后重试");
        }

        Long devUserId = newDevUserId == null ? task.getDevelopUserId() : newDevUserId;
        if (devUserId == null)
        {
            return AjaxResult.error("请选择返工后的开发人员");
        }
        SysUser devUser = sysUserMapper.selectUserById(devUserId);
        if (devUser == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(devUser.getStatus()))
        {
            return AjaxResult.error("开发人员「" + devUser.getNickName() + "」已停用，无法派发");
        }

        // 从返工点起重做：旧行整行归档，主表只重建返工点这一道
        int rebuiltRows = archiveAndRebuildFromSeq(task, fromSeq, processCode, fromName, devUser, remark);
        if (rebuiltRows < 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("工序已被其他操作改动，请刷新后重试");
        }
        if (rebuiltRows == 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("没有需要重做的工序");
        }
        int resetRows = rebuiltRows;

        /*
         * 只有已结单的任务需要重开。还在进行中的任务保持原状态 ——
         * 一道工序重做不该把整个任务打回起点。
         */
        boolean wasClosed = "40".equals(task.getTaskStatus());
        int reverted = 0;
        if (wasClosed)
        {
            int reopenRows = sysDevTaskMapper.reopenTask(taskId, SecurityUtils.getUsername(),
                    devUser.getUserId(), devUser.getUserName(), devUser.getNickName());
            if (reopenRows == 0)
            {
                support.markRollbackOnly();
                return AjaxResult.error("任务状态已变化，请刷新后重试");
            }
            // 任务重开时，已完成的需求表随之退回开发中
            List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
            if (fileIds == null || fileIds.isEmpty())
            {
                fileIds = new java.util.ArrayList<>();
                if (StringUtils.isNotEmpty(task.getSourceFileId()))
                {
                    fileIds.add(task.getSourceFileId());
                }
            }
            for (String fid : fileIds)
            {
                if (ReqStatusEnum.FINISHED.getCode().equals(fileReqFlowService.getStatus(fid)))
                {
                    AjaxResult flow = fileReqFlowService.changeStatus(fid, ReqActionEnum.REWORK, remark);
                    if (!support.isSuccess(flow))
                    {
                        support.markRollbackOnly();
                        return flow;
                    }
                    reverted++;
                }
            }
        }

        // 时间线：逐张表记一条
        List<String> logFiles = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (logFiles == null || logFiles.isEmpty())
        {
            logFiles = new java.util.ArrayList<>();
            if (StringUtils.isNotEmpty(task.getSourceFileId()))
            {
                logFiles.add(task.getSourceFileId());
            }
        }
        String desc = "逐工序返工：任务 " + task.getTaskNo() + " 从「" + fromName + "」重做，派给 "
                + devUser.getNickName() + "（本道已重派"
                + (wasClosed ? "，任务重开" : "，任务保持进行中") + "；返工前记录已归档）"
                + (StringUtils.isEmpty(remark) ? "" : "；说明：" + remark);
        for (String fid : logFiles)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, "rework", null, null, desc, null,
                        ReqStatusEnum.DEVELOPING.getCode());
            }
        }

        return AjaxResult.success("已返工，已派给「" + devUser.getNickName() + "」");
    }

    /**
     * 返工的核心动作：旧工序整行归档，主表只重建返工点这一道。
     * <p>
     * 为什么不再就地归零：
     * <ul>
     *   <li>就地归零会把返工点及其后所有工序一起赋给同一个人，
     *       与「工序必须串行推进」矛盾（开发人员待办里会凭空多出 N 条）；</li>
     *   <li>归零会清空 dev_finish_time / attach_* / verify_*，
     *       上一轮的工作内容彻底不可追溯。</li>
     * </ul>
     * 改用「归档 + 只重建返工点」后：
     * <ul>
     *   <li>旧行全字段搬进 {@code sys_file_dev_process_hist}，可查可下载附件；</li>
     *   <li>主表只剩返工点一道 {@code '0'}，后续工序无记录 →
     *       {@code listProcessDefs} 的串行解锁自然把它们置为「待前置完成」；</li>
     *   <li>归档行不在主表，{@code countFinishedByTaskIdAndLine} 不会把旧轮成绩
     *       当作本轮，因此不会提前结单。</li>
     * </ul>
     *
     * @param task       任务
     * @param fromSeq    返工点序号（含）
     * @param fromCode   返工点工序编码
     * @param fromName   返工点工序名（仅用于日志）
     * @param devUser    返工后派给谁
     * @param remark     返工说明
     * @return 重建的工序行数（多表任务返工点每表一道）
     */
    private int archiveAndRebuildFromSeq(com.ruoyi.file.domain.SysDevTask task, Integer fromSeq,
                                         String fromCode, String fromName,
                                         SysUser devUser, String remark)
    {
        Long taskId = task.getTaskId();
        DevLineEnum line = DevLineEnum.of(task.getLineType());
        if (line == null)
        {
            throw new IllegalStateException("无法识别的支线：" + task.getLineType());
        }

        /*
         * ① 归档：把 seq >= fromSeq 的旧行整行搬到历史表。
         * 返工点之前的工序不动，它们本就是本轮已完成的成果。
         */
        int round = fileDevProcessHistMapper.maxRoundByTaskId(taskId) + 1;
        String reason = "返工：从「" + fromName + "」重做"
                + (StringUtils.isEmpty(remark) ? "" : "；" + remark);
        int archived = fileDevProcessHistMapper.archiveFromSeq(taskId, fromSeq,
                SecurityUtils.getUsername(), reason, round, task.getTaskNo());

        // ② 删主表同批行
        int deleted = fileDevProcessMapper.deleteFromSeq(taskId, fromSeq);
        log.info("[AssignSvc]   返工归档：任务 {} 第 {} 轮，归档 {} 行 / 删除 {} 行（seq >= {}）",
                task.getTaskNo(), round, archived, deleted, fromSeq);

        /*
         * 并发守卫（CAS）：归档数必须等于删除数。
         *
         * 为什么必须有：返工对「进行中」的任务没有 CAS（只有已结单才走 reopenTask 的条件更新），
         * 两个派发人员同时点返工时：
         *   T1 insert...select 读到 N 行 → T2 insert...select 也读到 N 行
         *   → T1 delete 删 N 行 → T2 delete 删 0 行
         *   → 两边都重建返工点 → 同一 (task, file, code) 出现两行。
         * 后果不只是界面难看：countFinishedByTaskIdAndLine 数的是行数，
         * 重复行会把 finished 推高到 expected，导致任务在后续工序还没派时就提前结单，
         * 而 selectPendingDispatchFiles 又要求 task_status <> '40'，那道工序永远派不出去。
         *
         * 单写者路径下 archived 恒等于 deleted（谓词完全相同），所以这个校验不会误伤。
         * 返回 -1 表示冲突，由调用方转成友好提示并回滚。
         */
        if (archived <= 0 || archived != deleted)
        {
            log.warn("[AssignSvc]   返工归档不一致：归档 {} 行 / 删除 {} 行（task={} seq>={}），疑似并发操作",
                    archived, deleted, task.getTaskNo(), fromSeq);
            return -1;
        }

        // ③ 只为返工点重建一道，每张关联表各一道
        List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new ArrayList<>();
            if (StringUtils.isNotEmpty(task.getSourceFileId()))
            {
                fileIds.add(task.getSourceFileId());
            }
        }
        if (fileIds.isEmpty())
        {
            return 0;
        }
        DevLineEnum.ProcessDef def = findProcessDef(line, fromCode);
        List<FileDevProcess> rebuilt = new ArrayList<>();
        for (String fid : fileIds)
        {
            FileDevProcess p = new FileDevProcess();
            p.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
            p.setFileId(fid);
            p.setTaskId(taskId);
            p.setLineType(task.getLineType());
            p.setProcessCode(fromCode);
            p.setProcessName(fromName);
            p.setSeqNo(fromSeq);
            p.setNeedAttach(def != null && def.isNeedAttach() ? "1" : "0");
            p.setStatus(AssignSupport.PROCESS_NOT_STARTED);
            p.setDevUserId(devUser.getUserId());
            p.setDevUserName(devUser.getUserName());
            p.setCreateBy(SecurityUtils.getUsername());
            rebuilt.add(p);
        }
        fileDevProcessMapper.batchInsertFileDevProcess(rebuilt);
        log.info("[AssignSvc]   返工重建：任务 {} 第 {} 道「{}」→ {}，覆盖 {} 张表",
                task.getTaskNo(), fromSeq, fromName, devUser.getNickName(), rebuilt.size());
        writeReworkLog(task, fromSeq, fromName, devUser.getNickName());
        return rebuilt.size();
    }

    /** 返工记到工业化单日志上；未挂单的任务不记 */
    private void writeReworkLog(com.ruoyi.file.domain.SysDevTask task, Integer fromSeq,
                                String fromName, String devNick)
    {
        try
        {
            com.ruoyi.file.domain.SysIndProdTask bind =
                    sysIndProdTaskMapper.selectByTaskId(task.getTaskId());
            if (bind == null)
            {
                return;
            }
            com.ruoyi.file.domain.SysIndParam ind = sysIndParamMapper.selectById(bind.getParamId());
            com.ruoyi.file.domain.SysIndParamLog entry = new com.ruoyi.file.domain.SysIndParamLog();
            entry.setLogId(String.valueOf(cn.hutool.core.util.IdUtil.getSnowflake().nextId()));
            entry.setParamId(bind.getParamId());
            entry.setIndustrialCode(ind == null ? "" : ind.getIndustrialCode());
            entry.setChangeType("rework");
            entry.setFieldName("返工");
            entry.setOldValue(task.getTaskNo());
            entry.setNewValue("第" + fromSeq + "道「" + fromName + "」→ " + devNick);
            entry.setOperBy(SecurityUtils.getUsername());
            sysIndParamMapper.insertLog(entry);
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc]   返工日志写入失败 taskId={}", task.getTaskId(), e);
        }
    }

    /** 在支线定义里按编码找工序；找不到返回 null */
    private DevLineEnum.ProcessDef findProcessDef(DevLineEnum line, String processCode)
    {
        if (line == null || processCode == null)
        {
            return null;
        }
        for (DevLineEnum.ProcessDef d : line.allProcesses())
        {
            if (processCode.equals(d.getCode()))
            {
                return d;
            }
        }
        return null;
    }
}
