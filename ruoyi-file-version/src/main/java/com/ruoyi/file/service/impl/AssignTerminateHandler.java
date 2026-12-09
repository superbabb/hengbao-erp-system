package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 终止处理器：关闭派发、终止本线与不适用工序补建。 */
@Slf4j
@Component
public class AssignTerminateHandler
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
    private IFileOperLogService fileOperLogService;

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysIndParamMapper sysIndParamMapper;

    @Autowired
    private AssignSupport support;

    @Autowired
    private AssignProcessHandler processHandler;

    @Autowired
    private com.ruoyi.file.assign.AssignClose assignClose;

    @Autowired
    private com.ruoyi.file.assign.AssignTaskLookup taskLookup;

    @Autowired
    private com.ruoyi.file.assign.AssignTerminateLog terminateLog;

    /* ================================================================
       关闭派发
       ================================================================ */

    public AjaxResult closePendingDispatch(String assignId, String remark)
    {
        try
        {
            return AjaxResult.success(assignClose.close(assignId, remark));
        }
        catch (ServiceException e)
        {
            return AjaxResult.error(e.getMessage());
        }
    }

    /*终止本线（关闭派发 / 结束本线 二合一）*/

    @Transactional(rollbackFor = Exception.class)
    public AjaxResult terminateLine(String assignId, String lineType, String remark)
    {
        log.info("[AssignSvc] ===== terminateLine 终止本线开始 ===== assignId={} lineType={} 用户={}",
                assignId, lineType, support.curUserBrief());
        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录不能为空");
        }
        /*
         * 无需求表任务：待分派列表用 'TASK:<taskId>' 作为合成身份。
         * 这类任务没有组级派发记录，终止只能直接作用在任务上。
         */
        if (assignId.startsWith(AssignSupport.TASK_ID_PREFIX))
        {
            return terminateNoFileTask(assignId.substring(AssignSupport.TASK_ID_PREFIX.length()), lineType, remark);
        }
        /*
         * 组合：组合派发不写 sys_file_assign，待分派列表用 'COMBO:<comboId>' 合成身份，
         * 直查派发表必然为空。
         */
        if (assignId.startsWith(AssignSupport.COMBO_ID_PREFIX))
        {
            return terminateCombo(assignId.substring(AssignSupport.COMBO_ID_PREFIX.length()),
                    lineType, remark);
        }
        /* 工业化单：只结这张单的任务，该版本的组级派发留给其他单 */
        if (assignId.startsWith(AssignSupport.ORDER_ID_PREFIX))
        {
            return terminateOrder(assignId.substring(AssignSupport.ORDER_ID_PREFIX.length()),
                    lineType, remark);
        }
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            return AjaxResult.error("派发记录不存在，请刷新后重试");
        }
        if (!AssignSupport.LEVEL_GROUP.equals(assign.getAssignLevel()))
        {
            return AjaxResult.error("只能终止组级派发");
        }
        if ("1".equals(assign.getCloseFlag()))
        {
            return AjaxResult.error("本次派发已终止，请刷新列表");
        }
        DevGroupEnum group = DevGroupEnum.of(assign.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + assign.getGroupCode());
        }
        // 权限：本组的派发人员，或管理员
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole()))
        {
            return AjaxResult.error("你不是本组派发人员");
        }

        List<String> fileIds = taskLookup.resolveAssignFileIds(assign);

        /*
         * 逐表分流 —— 这是「一个按钮」的全部机关：
         *   未建任务 → 没有任何工序，撤回派发；
         *   已建任务 → 有工序在跑，补建「不适用」后结单。
         * 两张表分属不同分支时各走各的，互不影响。
         */
        int closed = 0;
        int reverted = 0;
        int endedTasks = 0;
        int skipped = 0;
        // 多表共用一个任务时只在第一张表上处理一次，避免重复补建与重复计数
        java.util.Set<String> handledFiles = new java.util.HashSet<>();
        for (String fid : fileIds)
        {
            if (handledFiles.contains(fid))
            {
                continue;
            }
            handledFiles.add(fid);
            /*
             * 分流判据用「未结单任务」而不是「任务」：
             * 任务已结单说明这条线本段活已经跑完，剩下要做的只是撤回派发记录，
             * 不应该再去补建「不适用」工序。
             *
             * 任务按本次派发记录定位，不按「表 + 组」猜：
             * 工业化组同一张表可能有旧版本、新版本两条任务并行，
             * 按表猜会同时命中两条，新旧版本都无法单独结束。
             */
            List<com.ruoyi.file.domain.SysDevTask> hits =
                    taskLookup.findOpenTasksOfAssign(fid, assign.getAssignId());
            if (hits.isEmpty())
            {
                /*
                 * 本派发记录下没挂任务。可能是旧数据：任务建得早，没有 source_assign_id。
                 * 此时若本组还有其他未结单任务，不能直接关 —— 那条任务可能就属于本记录。
                 * 只在「全部未结单任务都不带派发记录」时才接回它们，否则报错让人工处理。
                 */
                int otherOpen = sysDevTaskMapper.countUnfinishedTaskByFileAndGroup(
                        fid, assign.getGroupCode());
                if (otherOpen > 0)
                {
                    List<com.ruoyi.file.domain.SysDevTask> legacy =
                            taskLookup.findUnattributedOpenTasks(fid, assign.getGroupCode(), lineType);
                    if (legacy.size() == 1)
                    {
                        hits = legacy;
                    }
                    else
                    {
                        support.markRollbackOnly();
                        return AjaxResult.error(StringUtils.isEmpty(lineType)
                                ? "本组有多条支线在做，请到逐工序页面终止"
                                : "这条线没有进行中的任务");
                    }
                }
            }
            if (hits.isEmpty())
            {
                int[] stats = new int[2];
                AjaxResult r = closeOfFile(fid, assign.getGroupCode(), remark, stats, assign.getAssignId());
                if (!support.isSuccess(r))
                {
                    support.markRollbackOnly();
                    return r;
                }
                closed += stats[0];
                reverted += stats[1];
            }
            else
            {
                if (hits.size() > 1)
                {
                    support.markRollbackOnly();
                    return AjaxResult.error("这条线有多个未结单任务，请先处理");
                }
                com.ruoyi.file.domain.SysDevTask task = hits.get(0);
                // 同一任务覆盖的其他表随本次一并处理
                List<String> covered = sysDevTaskMapper.selectFileIdsByTaskId(task.getTaskId());
                if (covered != null)
                {
                    handledFiles.addAll(covered);
                }
                int[] stats = new int[1];
                AjaxResult r = endLineOfTask(task, remark, stats);
                if (!support.isSuccess(r))
                {
                    support.markRollbackOnly();
                    return r;
                }
                endedTasks++;
                skipped += stats[0];
            }
        }

        if (closed == 0 && endedTasks == 0)
        {
            return AjaxResult.error("没有可终止的内容，请刷新后重试");
        }

        log.info("[AssignSvc]   terminateLine 结果：结束任务 {} 个（跳过 {} 道），关闭派发 {} 条，退回归档 {} 张",
                endedTasks, skipped, closed, reverted);
        return AjaxResult.success("已终止");
    }

    /**
     * 终止无需求表任务。
     * <p>
     * 这类任务没有组级派发记录，待分派列表用 {@code TASK:<taskId>} 传上来。
     * 与有表任务的「已建任务」分支同路：补建后续工序为【不适用】后结单。
     *
     * @param taskIdStr 任务 ID 字符串
     * @param lineType  支线（可空；不为空时须与任务一致）
     * @param remark    终止原因
     * @return 结果
     */
    private AjaxResult terminateNoFileTask(String taskIdStr, String lineType, String remark)
    {
        Long taskId;
        try
        {
            taskId = Long.valueOf(taskIdStr.trim());
        }
        catch (Exception e)
        {
            return AjaxResult.error("任务标识无效，请刷新后重试");
        }
        com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return AjaxResult.error("任务不存在，请刷新后重试");
        }
        if (AssignSupport.TASK_CLOSED.equals(task.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，无需终止");
        }
        if (StringUtils.isNotEmpty(lineType) && !lineType.equals(task.getLineType()))
        {
            return AjaxResult.error("支线与任务不一致，请刷新后重试");
        }
        // 权限：本组派发人员或管理员
        DevGroupEnum group = DevGroupEnum.of(task.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + task.getGroupCode());
        }
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole()))
        {
            return AjaxResult.error("你不是本组派发人员");
        }
        int[] stats = new int[1];
        AjaxResult r = endLineOfTask(task, remark, stats);
        if (!support.isSuccess(r))
        {
            support.markRollbackOnly();
            return r;
        }
        log.info("[AssignSvc]   无表任务 {} 终止：补建不适用工序 {} 道", task.getTaskNo(), stats[0]);
        return AjaxResult.success("已终止");
    }

    /**
     * 终止一张工业化单。
     * 只结这张单已有的任务，不关闭该版本的组级派发，同版本的其他单还可以继续派。
     */
    private AjaxResult terminateOrder(String paramId, String lineType, String remark)
    {
        if (StringUtils.isEmpty(paramId))
        {
            return AjaxResult.error("工业化单无效");
        }
        com.ruoyi.file.domain.SysIndParam order = sysIndParamMapper.selectById(paramId);
        if (order == null || "1".equals(order.getDelFlag()))
        {
            return AjaxResult.error("工业化单不存在");
        }
        if (!SecurityUtils.isAdmin()
                && !SecurityUtils.hasRole(DevGroupEnum.INDUSTRIAL.getDispatcherRole()))
        {
            return AjaxResult.error("你不是本组派发人员");
        }
        List<com.ruoyi.file.domain.SysDevTask> open =
                sysDevTaskMapper.selectOpenTasksByParam(paramId, lineType);
        if (open == null || open.isEmpty())
        {
            return AjaxResult.error("这张单没有未结单任务");
        }
        for (com.ruoyi.file.domain.SysDevTask t : open)
        {
            int[] stats = new int[1];
            AjaxResult r = endLineOfTask(t, remark, stats);
            if (!support.isSuccess(r))
            {
                support.markRollbackOnly();
                return r;
            }
        }
        log.info("[AssignSvc] 工业化单 {} 已终止，结单任务 {} 条", order.getIndustrialCode(), open.size());
        return AjaxResult.success("已终止");
    }

    /**
     * 终止组合。
     * <p>
     * 两种入口，语义不同：
     * <ul>
     *   <li>待派发页的「终止」（lineType 为空）：置 close_flag，并逐任务结单
     *       （未派出的工序补建为【不适用】）；与普通工业化线一致；</li>
     *   <li>派发页的「结束本线」（lineType 非空）：只结单该支线的任务，
     *       不置 close_flag —— 组合还有其他支线在跑。</li>
     * </ul>
     * 组合派发不写 sys_file_assign，不能复用 closeOfFile：
     * 它会因查不到打开中的派发而误判表已完成。
     */
    private AjaxResult terminateCombo(String comboId, String lineType, String remark)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return AjaxResult.error("组合标识无效，请刷新后重试");
        }
        com.ruoyi.file.domain.SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
        if (combo == null || "1".equals(combo.getDelFlag()))
        {
            return AjaxResult.error("组合不存在，请刷新后重试");
        }
        if (!"1".equals(combo.getStatus()))
        {
            return AjaxResult.error("该组合不在「已派发」状态，无需终止");
        }
        DevGroupEnum group = DevGroupEnum.of(combo.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + combo.getGroupCode());
        }
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole()))
        {
            return AjaxResult.error("你不是本组派发人员");
        }

        // 派发页「结束本线」：只结单该支线，不动组合状态
        if (StringUtils.isNotEmpty(lineType))
        {
            List<com.ruoyi.file.domain.SysDevTask> ofLine =
                    sysDevTaskMapper.selectOpenTaskByCombo(comboId, lineType);
            if (ofLine == null || ofLine.isEmpty())
            {
                return AjaxResult.error("该支线没有未结单任务，无需结束");
            }
            for (com.ruoyi.file.domain.SysDevTask t : ofLine)
            {
                int[] stats = new int[1];
                AjaxResult r = endLineOfTask(t, remark, stats);
                if (!support.isSuccess(r))
                {
                    support.markRollbackOnly();
                    return r;
                }
            }
            log.info("[AssignSvc] 组合 {} 的支线 {} 已结束（任务 {} 条）", comboId, lineType, ofLine.size());
            return AjaxResult.success("已结束该支线");
        }

        /*
         * 整体终止：先置终止标记，再逐任务结单。
         * 顺序不能倒：结单最后一个任务会触发 finishComboIfDone，
         * 先把 close_flag 置 '1' 才能让 markComboFinished 跳过，
         * 避免组合被翻成「已完成」。
         * 事务由调用方持有，结单失败时 markRollbackOnly 会连标记一起撤销。
         */
        int rows = sysReqComboMapper.markComboClosed(comboId,
                SecurityUtils.getUsername(), support.currentNickName(), remark);
        if (rows <= 0)
        {
            support.markRollbackOnly();
            return AjaxResult.error("该组合已变化，请刷新后重试");
        }

        List<com.ruoyi.file.domain.SysDevTask> openTasks =
                sysDevTaskMapper.selectOpenTasksOfCombo(comboId);
        int ended = 0;
        int skipped = 0;
        if (openTasks != null)
        {
            for (com.ruoyi.file.domain.SysDevTask t : openTasks)
            {
                int[] stats = new int[1];
                AjaxResult r = endLineOfTask(t, remark, stats);
                if (!support.isSuccess(r))
                {
                    support.markRollbackOnly();
                    return r;
                }
                ended++;
                skipped += stats[0];
            }
        }

        log.info("[AssignSvc] 组合 {} 已终止：结单任务 {} 条，补建不适用工序 {} 道",
                comboId, ended, skipped);
        return AjaxResult.success("已终止");
    }

    /**
     * 关闭某一条派发记录。
     * <p>
     * 只关本次那条：工业化组同一张表可有多条版本的组级派发，
     * 按「表 + 组」一把全关会把另一版本的派发也一并撤掉。
     *
     * @param fileId    需求表 ID
     * @param groupCode 组编码
     * @param remark    关闭原因
     * @param stats     出参：stats[0] = 关闭的记录数，stats[1] = 是否退回已归档（0/1）
     * @param assignId  本次要关闭的组级派发记录 ID
     * @return 成功返回 success；需要中断时返回错误结果
     */
    private AjaxResult closeOfFile(String fileId, String groupCode, String remark, int[] stats,
                                   String assignId)
    {
        String closeBy = SecurityUtils.getUsername();
        String closeByName = support.currentNickName();
        FileAssign target = fileAssignMapper.selectFileAssignById(assignId);
        int closedOfFile = 0;
        if (target != null && !"1".equals(target.getCloseFlag()))
        {
            /* 老体系（v1）派到人会写 staff 线；已有人接手就不能关闭 */
            List<FileAssign> lines = fileAssignMapper.selectLineAssigns(fileId, target.getAssignId());
            if (lines != null && !lines.isEmpty())
            {
                return AjaxResult.error("该派发已有人接手");
            }
            closedOfFile += fileAssignMapper.closeGroupAssign(target.getAssignId(),
                    closeBy, closeByName, remark);
        }
        if (closedOfFile == 0)
        {
            return AjaxResult.success();
        }
        stats[0] = closedOfFile;

        /* 该表已无其他未关闭的组级派发 → 退回已归档 */
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        String logRemark = (group == null ? groupCode : group.getLabel()) + "：本次派发作废"
                + (StringUtils.isEmpty(remark) ? "" : "；原因：" + remark);
        boolean revertedThis = false;
        if (fileAssignMapper.countOpenGroupAssignByFile(fileId, null) == 0
                && ReqStatusEnum.DEVELOPING.getCode().equals(fileReqFlowService.getStatus(fileId)))
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(fileId,
                    ReqActionEnum.CLOSE_ASSIGN, logRemark);
            if (!support.isSuccess(flowResult))
            {
                return flowResult;
            }
            stats[1] = 1;
            revertedThis = true;
        }
        if (!revertedThis)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fileId);
            if (fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, ReqActionEnum.CLOSE_ASSIGN.getOperType(),
                        null, null, logRemark, null, null);
            }
        }
        return AjaxResult.success();
    }

    /**
     * 版本升级：强制作废一张表在本组的旧任务。
     * <p>
     * 与 {@link #endLineOfTask} 的差异：
     * <ul>
     *   <li>工序 0（未开始）/ 1（待验收）不拦截，直接置 9 作废；</li>
     *   <li>工序 2（已通过）保留；</li>
     *   <li>结单后<b>不</b>调 {@code tryFinish} 收口需求 —— 旧组作废后需求仍是 50，
     *       否则单组场景会被推成 60，紧接着的新版本派发就报「已全部完成」；</li>
     *   <li>不调 {@code finishComboIfDone}，避免组合被翻成已完成。</li>
     * </ul>
     *
     * @param task   待作废的任务（状态未结单）
     * @param remark 作废原因
     * @return 结果
     */
    public AjaxResult forceEndLineOfTask(com.ruoyi.file.domain.SysDevTask task, String remark)
    {
        if (task == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (AssignSupport.TASK_CLOSED.equals(task.getTaskStatus()))
        {
            // 已结单：无需处理，幂等返回
            return AjaxResult.success();
        }
        Long taskId = task.getTaskId();
        List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (fileIds == null || fileIds.isEmpty())
        {
            if (StringUtils.isNotEmpty(task.getSourceFileId()))
            {
                fileIds = new ArrayList<>();
                fileIds.add(task.getSourceFileId());
            }
            else
            {
                return AjaxResult.error("任务没有关联需求表");
            }
        }

        String mark = AssignSupport.VERSION_VOID_MARK
                + (StringUtils.isEmpty(remark) ? "" : "：" + remark);

        // 1. 未完结工序（0 / 1）全部作废，已完成（2）保留
        int voided = 0;
        for (String fid : fileIds)
        {
            voided += fileDevProcessMapper.voidUnfinishedByFileAndTask(taskId, fid, mark);
        }

        // 2. 支线未派出的工序补建为「不适用」，否则预期工序数对不上，任务永远结不了单
        DevLineEnum line = DevLineEnum.of(task.getLineType());
        if (line == null)
        {
            return AjaxResult.error("支线无法识别");
        }
        List<FileDevProcess> existing = fileDevProcessMapper.selectByTaskId(taskId);
        Set<String> seen = new LinkedHashSet<>();
        if (existing != null)
        {
            for (FileDevProcess p : existing)
            {
                seen.add(p.getFileId() + "|" + p.getProcessCode());
            }
        }
        List<FileDevProcess> created = new ArrayList<>();
        List<DevLineEnum.ProcessDef> defs = taskLookup.lineDefsOf(task, line);
        for (String fid : fileIds)
        {
            for (int i = 0; i < defs.size(); i++)
            {
                DevLineEnum.ProcessDef def = defs.get(i);
                if (seen.contains(fid + "|" + def.getCode()))
                {
                    continue;
                }
                FileDevProcess np = new FileDevProcess();
                np.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
                np.setFileId(fid);
                np.setTaskId(taskId);
                np.setLineType(line.getCode());
                np.setProcessCode(def.getCode());
                np.setProcessName(def.getName());
                np.setSeqNo(i + 1);
                np.setNeedAttach(def.isNeedAttach() ? "1" : "0");
                np.setStatus(AssignSupport.PROCESS_VOID);
                np.setDevRemark(mark);
                np.setCreateBy(SecurityUtils.getUsername());
                created.add(np);
                seen.add(fid + "|" + def.getCode());
            }
        }
        if (!created.isEmpty())
        {
            fileDevProcessMapper.batchInsertFileDevProcess(created);
        }

        // 3. 结单：只改 task_status / close_*，不走 recalcTaskClose
        int rows = sysDevTaskMapper.markTaskClosed(taskId, SecurityUtils.getUsername());
        if (rows == 0)
        {
            // 实际只有 20 / 40 两种状态；这行只在数据异常时出现，留痕便于排查
            log.warn("[AssignSvc] 任务 {} 状态={} 无法结单（markTaskClosed 影响 0 行），可能仍会阻塞新版本",
                    task.getTaskNo(), task.getTaskStatus());
        }
        String desc = "版本升级：旧版本任务作废（作废工序 " + (voided + created.size()) + " 道）"
                + (StringUtils.isEmpty(remark) ? "" : "；原因：" + remark);
        for (String fid : fileIds)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, "end_line", null, null, desc, null, null);
            }
        }
        terminateLog.write(task, terminateLog.before(task, remark), remark);
        log.info("[AssignSvc] 任务 {} 版本升级强制作废：作废 {} 道，补建 {} 道，结单影响行数={}",
                task.getTaskNo(), voided, created.size(), rows);
        return AjaxResult.success();
    }

    /**
     * 结束一张表在本组某条支线上的任务：把尚未派出的工序补建。
     * @param stats stats[0] = 补建的工序数
     * @return 成功返回 success
     */
    private AjaxResult endLineOfTask(com.ruoyi.file.domain.SysDevTask task,
                                     String remark, int[] stats)
    {
        if (AssignSupport.TASK_CLOSED.equals(task.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单");
        }
        DevLineEnum line = DevLineEnum.of(task.getLineType());
        if (line == null)
        {
            return AjaxResult.error("支线无法识别");
        }

        Long taskId = task.getTaskId();
        // 终止前的快照：补建工序与结单都会改状态，必须提前取
        String beforeSnapshot = terminateLog.before(task, remark);
        List<FileDevProcess> existing = fileDevProcessMapper.selectByTaskId(taskId);
        if (existing == null || existing.isEmpty())
        {
            return AjaxResult.error("任务还没有工序记录");
        }
        // 只允许在「本段工作已收口」时结束：不能绕过验收
        for (FileDevProcess p : existing)
        {
            String name = StringUtils.isEmpty(p.getProcessName()) ? p.getProcessCode() : p.getProcessName();
            if (AssignSupport.PROCESS_NOT_STARTED.equals(p.getStatus()))
            {
                return AjaxResult.error("工序「" + name + "」还在进行中");
            }
            if (AssignSupport.PROCESS_PENDING_VERIFY.equals(p.getStatus()))
            {
                return AjaxResult.error("工序「" + name + "」待验收");
            }
        }

        // 已存在的 (file_id + 工序编码)，用于判重（工序表无业务唯一约束，只能在应用层判）
        Set<String> seen = new LinkedHashSet<>();
        for (FileDevProcess p : existing)
        {
            seen.add(p.getFileId() + "|" + p.getProcessCode());
        }

        List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new ArrayList<>();
            if (StringUtils.isNotEmpty(task.getSourceFileId()))
            {
                fileIds.add(task.getSourceFileId());
            }
        }
        /*
         * 无需求表任务：既没有中间表行、也没有 source_file_id。
         * 它的工序用 NOFILE:<taskId> 作 file_id 占位，补建的不适用工序沿用它，
         * 与已有工序保持同一个归属键（recalcTaskClose 会按 1 张表算预期工序数）。
         */
        if (fileIds.isEmpty())
        {
            for (FileDevProcess p : existing)
            {
                if (StringUtils.isNotEmpty(p.getFileId()))
                {
                    fileIds.add(p.getFileId());
                    break;
                }
            }
        }
        if (fileIds.isEmpty())
        {
            return AjaxResult.error("任务没有关联需求表");
        }

        String mark = AssignSupport.NOT_APPLICABLE_MARK + "派发人员终止本线"
                + (StringUtils.isEmpty(remark) ? "" : "：" + remark);
        List<FileDevProcess> created = new ArrayList<>();
        List<DevLineEnum.ProcessDef> defs = taskLookup.lineDefsOf(task, line);
        for (String fid : fileIds)
        {
            for (int i = 0; i < defs.size(); i++)
            {
                DevLineEnum.ProcessDef def = defs.get(i);
                if (seen.contains(fid + "|" + def.getCode()))
                {
                    continue;
                }
                FileDevProcess np = new FileDevProcess();
                np.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
                np.setFileId(fid);
                np.setTaskId(taskId);
                np.setLineType(line.getCode());
                np.setProcessCode(def.getCode());
                np.setProcessName(def.getName());
                np.setSeqNo(i + 1);
                np.setNeedAttach(def.isNeedAttach() ? "1" : "0");
                np.setStatus(AssignSupport.PROCESS_VOID);
                np.setDevRemark(mark);
                np.setCreateBy(SecurityUtils.getUsername());
                created.add(np);
                seen.add(fid + "|" + def.getCode());
            }
        }

        if (created.isEmpty())
        {
            /*
             * 已全部标记过：幂等。
             * 仍跑一次结单判定 —— 任务可能因上一次调用中途失败而停在 20，
             * 这里不重试的话它永远结不了单。advanceTaskIfProcessesDone 本身幂等。
             */
            log.info("[AssignSvc] 任务 {} 的支线 {} 已全部标记不适用，幂等返回（重试结单判定）",
                    taskId, task.getLineType());
            processHandler.advanceTaskIfProcessesDone(existing.get(0));
            // 上次可能因中途失败停在 20，本次结单成功也要留下记录
            terminateLog.write(task, beforeSnapshot, remark);
            return AjaxResult.success();
        }
        fileDevProcessMapper.batchInsertFileDevProcess(created);
        stats[0] = created.size();
        log.info("[AssignSvc] 任务 {}（{}）终止本线：补建不适用工序 {} 道，覆盖 {} 张表",
                task.getTaskNo(), line.getLabel(), created.size(), fileIds.size());

        String desc = "结束本线：「" + line.getLabel() + "」跳过 " + created.size()
                + " 道后续工序（未派出的标记为不适用）"
                + (StringUtils.isEmpty(remark) ? "" : "；原因：" + remark);
        for (String fid : fileIds)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, "end_line", null, null, desc, null, null);
            }
        }

        // 补建的工序正好可以作为结单判定的入口
        processHandler.advanceTaskIfProcessesDone(created.get(0));
        terminateLog.write(task, beforeSnapshot, remark);
        return AjaxResult.success();
    }
}
