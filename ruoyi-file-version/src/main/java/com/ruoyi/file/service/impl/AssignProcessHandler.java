package com.ruoyi.file.service.impl;

import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.service.IFileReqFlowService;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 过程处理器：工序提交、验收、任务结单与整单收口。 */
@Slf4j
@Component
public class AssignProcessHandler
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    /** 工序验收完后推进所属任务状态 */
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 工业化单与任务关联：结单口径按单的数据类型定末端道数 */
    @Autowired
    private com.ruoyi.file.devtask.IndOrderLookup indOrderLookup;

    /** 工业化单：组包名回写 */
    @Autowired
    private com.ruoyi.file.mapper.SysIndParamMapper sysIndParamMapper;

    /** 组合派发：读组合与成员 */
    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    /** 站内通知：工序提交后提醒本组派发人员 */
    @Autowired
    private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

    @Autowired
    private AssignSupport support;

    /* ================================================================
       开发人员：提交过程完成
       ================================================================ */

    @Transactional(rollbackFor = Exception.class)
    public AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark,
                                      String packageName, java.util.List<String> svnUrls,
                                      String industrialCode)
    {
        log.info("[AssignSvc] completeProcess 入参 processId={} remark={} 包名={} 编号={} 附件={} 用户={}",
                processId, remark, packageName, industrialCode,
                attachFile == null ? "无" : attachFile.getOriginalFilename(), support.curUserBrief());
        if (StringUtils.isEmpty(processId))
        {
            return AjaxResult.error("过程ID不能为空");
        }
        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("过程不存在");
        }
        // 归属校验：过程可以派给本人，也可以未指定人（由本组成员认领）
        boolean unassigned = process.getDevUserId() == null;
        if (unassigned)
        {
            if (!support.canClaimProcess(process))
            {
                return AjaxResult.error("只能完成本组的过程");
            }
        }
        else if (!SecurityUtils.getUserId().equals(process.getDevUserId()))
        {
            return AjaxResult.error("只能完成派给本人的过程");
        }
        // 只有「未开始」能提交；已提交的应当等验收，已完成的不用再动
        if (!AssignSupport.PROCESS_NOT_STARTED.equals(process.getStatus()))
        {
            return AjaxResult.error(support.isSelfServiceLine(process)
                    ? "该过程已完成"
                    : "该过程已提交，等待派发人员验收");
        }

        boolean hasNewFile = attachFile != null && !attachFile.isEmpty();
        // 要求附件的过程：本次未传且此前未存过附件时不允许提交
        if ("1".equals(process.getNeedAttach()) && !hasNewFile
                && StringUtils.isEmpty(process.getAttachPath()))
        {
            return AjaxResult.error("该过程需要上传附件后才能提交");
        }

        // 组工业化包：包名必填
        String pkgName = StringUtils.trim(packageName);
        if (AssignSupport.PROCESS_CODE_PACKAGE.equals(process.getProcessCode())
                && StringUtils.isEmpty(pkgName))
        {
            return AjaxResult.error("请填写包名");
        }

        /*
         * 组工业化包：工业化编号必填。
         * 单在检测表完成、派组包时才建，编号此时由承接人填。
         */
        String indCode = StringUtils.trim(industrialCode);
        String indParamId = null;
        if (AssignSupport.PROCESS_CODE_PACKAGE.equals(process.getProcessCode()))
        {
            if (StringUtils.isEmpty(indCode))
            {
                return AjaxResult.error("请填写工业化编号");
            }
            indParamId = indOrderLookup.paramIdOfTask(process.getTaskId());
            if (indParamId == null)
            {
                return AjaxResult.error("该任务尚未建立工业化单");
            }
            com.ruoyi.file.domain.SysIndParam dup =
                    sysIndParamMapper.selectByCode(indCode);
            if (dup != null && !indParamId.equals(dup.getParamId()))
            {
                return AjaxResult.error("工业化编号「" + indCode + "」已存在");
            }
        }

        String attachPath = process.getAttachPath();
        String attachName = process.getAttachName();
        if (hasNewFile)
        {
            try
            {
                String uploadDir = RuoYiConfig.getUploadPath() + "/process";
                attachPath = FileUploadUtils.upload(uploadDir, attachFile);
                attachName = attachFile.getOriginalFilename();
            }
            catch (Exception e)
            {
                log.error("过程附件上传失败：{}", processId, e);
                return AjaxResult.error("附件上传失败：" + e.getMessage());
            }
        }

        // 自助式的线（数据组）：完成即结束，直接置「已完成」，不经过验收
        boolean selfService = support.isSelfServiceLine(process);
        int rows;
        if (selfService)
        {
            rows = fileDevProcessMapper.markProcessFinishedDirectly(processId,
                    SecurityUtils.getUserId(), support.currentNickName(), attachPath, attachName, remark);
        }
        else if (process.getTaskId() != null)
        {
            /*
             * 一次派发为每张表各建一道工序（同任务 / 支线 / 编码），
             * 开发侧只看到一个条目，提交一次即把本人名下的那批一起提交。
             */
            rows = fileDevProcessMapper.markProcessFinishedByScope(process.getTaskId(),
                    process.getLineType(), process.getProcessCode(), SecurityUtils.getUserId(),
                    attachPath, attachName, remark);
        }
        else
        {
            rows = fileDevProcessMapper.markProcessFinished(processId, attachPath, attachName, remark);
        }
        if (rows == 0)
        {
            // 两个 update 的 where 都带 status='0'，走到这里说明并发下状态已被改过
            return AjaxResult.error("提交失败，该过程状态已变化，请刷新后重试");
        }

        if (AssignSupport.PROCESS_CODE_PACKAGE.equals(process.getProcessCode())
                && StringUtils.isNotEmpty(pkgName))
        {
            if (process.getTaskId() != null)
            {
                fileDevProcessMapper.updatePackageNameByScope(process.getTaskId(), process.getLineType(),
                        process.getProcessCode(), SecurityUtils.getUserId(), pkgName);
                // 同步到工业化单：任务详情与单列表要能看到包名
                String pkgParamId = indOrderLookup.paramIdOfTask(process.getTaskId());
                if (pkgParamId != null)
                {
                    sysIndParamMapper.updatePackageNameByParamId(pkgParamId, pkgName);
                }
            }
            else
            {
                fileDevProcessMapper.updatePackageNameById(processId, pkgName);
            }
        }

        // 开发填写的 SVN 地址：挂到工序上，历史附件保留不动
        if (svnUrls != null && !svnUrls.isEmpty())
        {
            String svnText = String.join("\n", svnUrls);
            if (process.getTaskId() != null)
            {
                fileDevProcessMapper.updateSvnUrlByScope(process.getTaskId(), process.getLineType(),
                        process.getProcessCode(), SecurityUtils.getUserId(), svnText);
            }
            else
            {
                fileDevProcessMapper.updateSvnUrlById(processId, svnText);
            }
        }

        // 组包提交：工业化编号落到单上
        if (indParamId != null)
        {
            sysIndParamMapper.updateIndustrialCodeByParamId(indParamId, indCode,
                    SecurityUtils.getUsername());
        }

        if (!selfService)
        {
            notifyProcessSubmittedQuietly(process);
            return AjaxResult.success("已提交，等待派发人员验收");
        }

        // 这条线完成可能直接导致整单完成
        AjaxResult finishResult = tryFinish(process.getFileId(), remark);
        if (finishResult != null)
        {
            return finishResult;
        }
        return AjaxResult.success("已完成 —— 该条线到此结束");
    }

    /* ================================================================
       派发人员：验收过程
       ================================================================ */

    /**
     * 工序提交后提醒本组派发人员验收。通知属于附加能力，异常不能影响提交结果。
     *
     * @param process 已提交的工序
     */
    private void notifyProcessSubmittedQuietly(FileDevProcess process)
    {
        try
        {
            if (process.getTaskId() == null)
            {
                return;
            }
            com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(process.getTaskId());
            if (task == null)
            {
                return;
            }
            sysUserNoticeService.notifyProcessSubmitted(task.getGroupCode(), task.getTaskNo(),
                    task.getProjectName(), support.currentNickName());
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 验收通知写入失败 processId={}", process.getProcessId(), e);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public AjaxResult verifyProcess(String processId, boolean pass, String remark)
    {
        log.info("[AssignSvc] verifyProcess 入参 processId={} pass={} remark={} 用户={}",
                processId, pass, remark, support.curUserBrief());
        if (StringUtils.isEmpty(processId))
        {
            return AjaxResult.error("过程ID不能为空");
        }
        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("过程不存在");
        }
        if (!AssignSupport.PROCESS_PENDING_VERIFY.equals(process.getStatus()))
        {
            return AjaxResult.error("该过程不在「待验收」状态，无需验收");
        }

        // 权限：该支线所属组的派发人员（或管理员）
        DevLineEnum line = DevLineEnum.of(process.getLineType());
        if (line == null)
        {
            return AjaxResult.error("过程记录的支线无效：" + process.getLineType());
        }
        DevGroupEnum group = support.groupOfLine(line);
        if (group == null)
        {
            return AjaxResult.error("支线「" + line.getLabel() + "」没有对应的组");
        }
        // 自助式的组（数据组）不需要验收：组内成员点完成即结束
        if (!group.requiresStaff())
        {
            return AjaxResult.error("「" + group.getLabel() + "」的线不需要验收 —— 组内成员点完成即结束");
        }
        AjaxResult permCheck = support.checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 通过 → '2' 已完成；不通过 → '0' 退回未开始，开发人员可重新提交
        String targetStatus = pass ? AssignSupport.PROCESS_FINISHED : AssignSupport.PROCESS_NOT_STARTED;
        int rows;
        if (process.getTaskId() != null)
        {
            // 同批次一起验收：一次派发为每张表各建一道工序，派发人员只看到一个条目
            rows = fileDevProcessMapper.markProcessVerifiedByScope(process.getTaskId(),
                    process.getLineType(), process.getProcessCode(), targetStatus,
                    SecurityUtils.getUsername(), support.currentNickName(), remark);
        }
        else
        {
            rows = fileDevProcessMapper.markProcessVerified(processId, targetStatus,
                    SecurityUtils.getUsername(), support.currentNickName(), remark);
        }
        if (rows == 0)
        {
            // where 带 status='1'，走到这里说明并发下状态已被改过
            return AjaxResult.error("验收失败，该过程状态已变化，请刷新后重试");
        }

        if (!pass)
        {
            return AjaxResult.success("已退回「" + process.getProcessName() + "」，开发人员可重新提交");
        }

        // 这条线是否已「组派发人员验收完毕」
        boolean lineDone = fileDevProcessMapper.countUnfinishedByAssignId(process.getAssignId()) == 0;
        String hint = "";
        if (lineDone && group.getParentCode() != null)
        {
            hint = "；该条线已验收完毕，等待「" + DevGroupEnum.labelOf(group.getParentCode())
                    + "」的派发组长验收";
        }

        // 该工序验收后，检查所属任务的工序是否已全部完结并推进任务状态
        advanceTaskIfProcessesDone(process);

        // 整单完成 → 50 → 60（由流转服务 CAS 保证幂等）
        AjaxResult finishResult = tryFinish(process.getFileId(), remark);
        if (finishResult != null)
        {
            return finishResult;
        }
        return AjaxResult.success("已验收通过" + hint);
    }

    /**
     * 工序验收通过后推进所属任务：该支线工序全部完结（'2' 或 '9'）时
     * 把任务 20 → 40 直接结单。
     */
    public void advanceTaskIfProcessesDone(FileDevProcess process)
    {
        Long taskId = process.getTaskId();
        if (taskId == null)
        {
            // 没有所属任务的工序（数据组的线、过渡期的老记录）不参与任务流转
            return;
        }
        recalcTaskClose(taskId);
    }

    public void recalcTaskClose(Long taskId)
    {
        if (taskId == null)
        {
            return;
        }
        /*
         * 与支线定义比对：该支线共几道工序，就要求几道均已完结
         * （'2' 验收通过 / '9' 已作废）。
         */
        com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        DevLineEnum line = task == null ? null : DevLineEnum.of(task.getLineType());
        if (line == null)
        {
            // 支线定义无法识别时，退回「任务下无未完成工序」判定
            log.warn("[AssignSvc] 任务 {} 的支线无法识别，按旧口径判定：{}",
                    taskId, task == null ? "<任务不存在>" : task.getLineType());
            if (sysDevTaskMapper.countUnfinishedByTaskId(taskId) > 0)
            {
                return;
            }
            int rows0 = sysDevTaskMapper.markTaskClosed(taskId, SecurityUtils.getUsername());
            log.info("[AssignSvc] 任务 {} 旧口径判定为完成 → 自动结单（影响行数={}）", taskId, rows0);
            finishComboIfDone(task == null ? null : task.getComboId());
            return;
        }

        /*
         * 结单判定：该支线在**每张关联表**上都已完成**每道工序定义**。
         * 预期工序数 = 关联表数 × 该任务实际工序定义数；
         * 工业化线的末端二选一，按任务所属工业化单的数据类型定。
         * 只看「未完结 = 0」会把「工业化线只派了前半段」误判为可结单。
         */
        int tableCount = sysDevTaskMapper.countFilesByTaskId(taskId);
        if (tableCount <= 0)
        {
            // 无关联表（无需求表的临时任务）退回按单表算
            tableCount = 1;
        }
        com.ruoyi.file.domain.SysIndParam bind = indOrderLookup.orderOfTask(taskId);
        int expected = tableCount * line.processesFor(bind == null ? null : bind.getDataType()).size();
        int finished = sysDevTaskMapper.countFinishedByTaskIdAndLine(taskId, task.getLineType());
        if (finished < expected)
        {
            log.info("[AssignSvc] 任务 {} 的支线「{}」预期 {} 道工序（{} 表 × {} 道），已完结 {} 道，暂不结单",
                    taskId, line.getLabel(), expected, tableCount, expected / Math.max(tableCount, 1), finished);
            return;
        }

        int rows = sysDevTaskMapper.markTaskClosed(taskId, SecurityUtils.getUsername());
        log.info("[AssignSvc] 任务 {} 的支线「{}」已全部完结（{} 道）→ 自动结单（影响行数={}）",
                taskId, line.getLabel(), finished, rows);

        // 组合任务：全部结单后把组合置为已完成
        finishComboIfDone(task.getComboId());

        // 结单后把任务覆盖的每一张需求表都收口（多表项目必须逐张处理）
        finishAllFilesOfTask(taskId, task.getSourceFileId());
    }

    /**
     * 组合下任务全部结单时，把组合置为已完成（status 1 → 2）。
     * 一条任务都没有时不动：组合可能刚派发、尚未建任务。
     */
    private void finishComboIfDone(String comboId)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return;
        }
        if (sysDevTaskMapper.countTaskByCombo(comboId) <= 0)
        {
            return;
        }
        if (sysDevTaskMapper.countUnfinishedTaskByCombo(comboId) > 0)
        {
            return;
        }
        int rows = sysReqComboMapper.markComboFinished(comboId);
        log.info("[AssignSvc] 组合 {} 的任务已全部结单 → 组合已完成（影响行数={}）", comboId, rows);
    }

    /**
     * 任务结单后，把它覆盖的每一张需求表都尝试收口（50 → 60）。
     * <p>
     * 一次派发可为项目下多张表建同一个任务，结单时必须逐张收口；
     * 只收口工序挂靠的那一张，会让其余表永久停在 50，项目状态也永远到不了 60。
     *
     * @param taskId         任务ID
     * @param fallbackFileId 中间表无记录时的回退文件（主文件）
     */
    private void finishAllFilesOfTask(Long taskId, String fallbackFileId)
    {
        java.util.List<String> fileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new java.util.ArrayList<>();
            if (StringUtils.isNotEmpty(fallbackFileId))
            {
                fileIds.add(fallbackFileId);
            }
        }
        for (String fid : fileIds)
        {
            AjaxResult r = tryFinish(fid, "开发任务已结单，自动标记需求已完成");
            if (r != null && !support.isSuccess(r))
            {
                log.warn("[AssignSvc] 任务 {} 结单后需求表 {} 收口失败：{}", taskId, fid, r.get("msg"));
            }
        }
        log.info("[AssignSvc] 任务 {} 结单后已逐张收口需求表 {} 张：{}", taskId, fileIds.size(), fileIds);
    }

  /* ================================================================
      整单完成判定
     ================================================================ */

    /**
     * 尝试把需求置为「已完成」（50 → 60）—— 需求收口的唯一入口。
     * <p>
     * 判据：所有已派到组的组都已做完（组下每条线的过程均验收完）。
     * 先锁需求行使并发收口串行化；状态已被他人改为 60 时按成功处理。
     *
     * @return 已流转则返回结果；未满足完成条件返回 {@code null}
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult tryFinish(String fileId, String remark)
    {
        /*
         * 无需求表任务的工序用 NOFILE:<taskId> 占位，不是真实需求表。
         * 直接返回 null（调用方按「无需收口」处理），否则会拿假 ID 去锁真实表。
         */
        if (StringUtils.isEmpty(fileId) || fileId.startsWith(AssignSupport.NO_FILE_KEY_PREFIX))
        {
            return null;
        }
        // 锁需求行，使并发收口请求串行化
        fileManageMapper.lockRowByFileId(fileId);

        if (!canFinish(fileId))
        {
            return null;
        }
        // 只经组合派做的表不会经过 50，直接 40 → 60
        ReqActionEnum action = ReqStatusEnum.ARCHIVED.getCode()
                .equals(fileReqFlowService.getStatus(fileId))
                ? ReqActionEnum.FINISH_FROM_ARCHIVED : ReqActionEnum.FINISH;
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, action, remark);
        if (!support.isSuccess(flowResult))
        {
            // 已被另一次收口推成 60，按成功处理
            String now = fileReqFlowService.getStatus(fileId);
            if (ReqStatusEnum.FINISHED.getCode().equals(now))
            {
                log.info("[AssignSvc] 收口时状态已被他人改为 60，按成功处理：fileId={}", fileId);
                return AjaxResult.success("—— 该需求所有已派支线均已完成，需求已标记为「已完成」");
            }
            return flowResult;
        }
        return AjaxResult.success("—— 该需求所有已派支线均已完成，需求已标记为「已完成」");
    }

    /** 所有已派的组是否都做完了 */
    private boolean canFinish(String fileId)
    {
        // 还有未完成的组合（未派发或已派发未完成）→ 不收口，等那条线也做完。
        // 未派发的也要算：否则表被其他组收口到 60 后，该组合就永远派不出去了。
        if (sysReqComboMapper.countUnfinishedComboByFile(fileId) > 0)
        {
            return false;
        }
        int comboCount = sysReqComboMapper.countCombosByFile(fileId);
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        query.setAssignLevel(AssignSupport.LEVEL_GROUP);
        List<FileAssign> groups = fileAssignMapper.selectFileAssignList(query);
        if (groups == null || groups.isEmpty())
        {
            // 只经组合派发、没有任何组级记录的表：组合已全完成即算完成
            return comboCount > 0;
        }
        for (FileAssign groupAssign : groups)
        {
            // 有组合的表工业化线由组合承载，钩了工业化组也不会派表，
            // 故工业组级记录不参与收口（含改造前的历史记录）。
            if (comboCount > 0
                    && DevGroupEnum.INDUSTRIAL.getCode().equals(groupAssign.getGroupCode()))
            {
                continue;
            }
            boolean done = isGroupDone(fileId, groupAssign);
            log.info("[AssignSvc] canFinish 组 {}（组级记录={}）完成={}",
                    groupAssign.getGroupCode(), groupAssign.getAssignId(), done);
            if (!done)
            {
                return false;
            }
        }
        return true;
    }

    /**
     * 某个组级派发是否已完成。
     * <p>
     * 组下有 staff 派发记录（数据组自助式线）→ 逐条看线是否完成；
     * 组下有开发任务（系统组 / 工业化组）→ 任务全部已结单才算完成；
     * 该组一条任务都没有时算未完成。
     */
    private boolean isGroupDone(String fileId, FileAssign groupAssign)
    {
        // ① 该组名下的 staff 派发记录（数据组自助式线）：逐条看线是否完成
        List<FileAssign> staffs = findStaffAssigns(fileId, groupAssign.getAssignId());
        if (!staffs.isEmpty())
        {
            for (FileAssign staffAssign : staffs)
            {
                if (!isLineDone(staffAssign))
                {
                    return false;
                }
            }
            return true;
        }

        /*
         * ② 该组名下的开发任务（系统组 / 工业化组）：经中间表统计覆盖该文件的
         * 全部任务，全部已结单（40）才算完成。
         * 一条任务都没有时：该组派发已关闭算完成（派发方已明确终止这条线），
         * 否则算未完成。不区分的话，派了组却从不派人建任务，需求会永远卡在开发中。
         */
        String groupCode = groupAssign.getGroupCode();
        int total = sysDevTaskMapper.countTaskByFileAndGroup(fileId, groupCode);
        if (total <= 0)
        {
            return "1".equals(groupAssign.getCloseFlag());
        }
        return sysDevTaskMapper.countUnfinishedTaskByFileAndGroup(fileId, groupCode) == 0;
    }

    /** 某个组级记录名下的全部人员级派发（每条对应一条支线） */
    private List<FileAssign> findStaffAssigns(String fileId, String groupAssignId)
    {
        // 查询包含返工线（rework）与人员级（staff）派发记录
        List<FileAssign> list = fileAssignMapper.selectLineAssigns(fileId, groupAssignId);
        return list == null ? new ArrayList<>() : list;
    }

    /** 一条线是否完成：过程全部验收完，且（子组的线）已被上级验收 */
    public boolean isLineDone(FileAssign staffAssign)
    {
        if (fileDevProcessMapper.countUnfinishedByAssignId(staffAssign.getAssignId()) > 0)
        {
            return false;
        }
        DevGroupEnum group = DevGroupEnum.of(staffAssign.getGroupCode());
        boolean needUpper = group != null && group.getParentCode() != null;
        if (!needUpper)
        {
            return true;
        }
        return staffAssign.getUpperVerifyTime() != null;
    }
}
