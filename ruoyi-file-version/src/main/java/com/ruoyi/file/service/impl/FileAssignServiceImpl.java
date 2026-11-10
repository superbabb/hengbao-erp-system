package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.DevAssignVo;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.domain.vo.ReqReportVo;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.service.IFileAssignService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 需求派发服务实现
 * @author ruoyi
 */
@Slf4j
@Service
public class FileAssignServiceImpl implements IFileAssignService
{
    /**
     * 数据组线的「待收取 / 已收取」列表。
     * <p>
     * {@code line_type='data'} 的工序中 {@code status='2'} 视为已收取，其余为待收取。
     *
     * @param done 非 "0" 时取已收取
     */
    @Override
    public List<Map<String, Object>> listDataGroupLines(String done)
    {
        return fileAssignMapper.selectDataGroupLines(done == null ? "0" : done);
    }

    // 线路编码由 DevLineEnum 维护，组编码与层级由 DevGroupEnum 维护，此处不重复定义常量

    /** 派发层级：组级（第 1、2 层都是派到「组」，用 group_code 区分是哪一层） */
    private static final String LEVEL_GROUP = "group";

    /** 派发层级：人员级（第 3 层） */
    private static final String LEVEL_STAFF = "staff";

    /** 派发层级：返工级（临时派单开出来的线） */
    private static final String LEVEL_REWORK = "rework";

    /** 过程状态：未开始（驳回退回后也回到这里） */
    private static final String PROCESS_NOT_STARTED = "0";

    /** 过程状态：待验收（开发人员已提交，等派发人员确认） */
    private static final String PROCESS_PENDING_VERIFY = "1";

    /** 过程状态：已完成（派发人员验收通过） */
    private static final String PROCESS_FINISHED = "2";

    /** 过程状态：已作废 / 不适用 */
    private static final String PROCESS_VOID = "9";

    /**
     * 「不适用」工序备注前缀。
     * <p>
     * 与历史「任务被强行关闭」留下的作废工序区分：那批靠 verify_remark 识别，
     * 本批靠 dev_remark 前缀。前端据此显示「不适用」而非「已作废」。
     */
    private static final String NOT_APPLICABLE_MARK = "【不适用】";

    /** 任务已结单（sys_dev_task.task_status） */
    private static final String TASK_CLOSED = "40";

    /** 无需求表任务的工序归属占位前缀（与 SysDevTaskServiceImpl 保持一致） */
    private static final String NO_FILE_KEY_PREFIX = "NOFILE:";

    /**
     * 无需求表任务在待分派列表里的合成身份前缀。
     * 这类任务没有 sys_file_assign 行，用 {@code TASK:<taskId>} 与真实派发记录区分。
     */
    private static final String TASK_ID_PREFIX = "TASK:";

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

    /** 工序验收完后推进所属任务状态 */
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 组合派发：读组合与成员 */
    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    /** 返工时旧工序的归档表 */
    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessHistMapper fileDevProcessHistMapper;

    /** 站内通知：工序提交后提醒本组派发人员 */
    @Autowired
    private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

    /** 任务变更日志：终止本线时补一条快照，供详情页「修改记录」查看 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskChangeLogMapper sysDevTaskChangeLogMapper;

    /* ================================================================
       第 1 层：审核派发到组
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark,
                                     List<String> requirementList)
    {
        return assignToGroupInternal(fileId, groupCodes, remark, requirementList);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult advanceToDeveloping(String fileId, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持派发");
        }
        return advanceStatusOnly(fileId, remark);
    }

    /**
     * 只推进需求表状态 40 → 50，不写组级派发记录。已为开发中时幂等成功。
     */
    private AjaxResult advanceStatusOnly(String fileId, String remark)
    {
        String current = fileReqFlowService.getStatus(fileId);
        if (ReqStatusEnum.FINISHED.getCode().equals(current))
        {
            return AjaxResult.error("该需求开发已全部完成，如需重新开启线路请走「临时派单」");
        }
        if (ReqStatusEnum.ARCHIVED.getCode().equals(current))
        {
            return fileReqFlowService.changeStatus(fileId, ReqActionEnum.ASSIGN, remark);
        }
        if (!ReqStatusEnum.DEVELOPING.getCode().equals(current))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(current)
                    + "」，不可派发（仅「已归档」或「开发中」可派发）");
        }
        return AjaxResult.success();
    }

    /**
     * 「派发到组」的实现：把需求派到数据组 / 系统组 / 工业化组。
     */
    private AjaxResult assignToGroupInternal(String fileId, List<String> groupCodes, String remark,
                                             List<String> requirementList)
    {
        log.info("[AssignSvc] assignToGroupInternal 入口 fileId={} groupCodes={} remark={} 用户={}",
                fileId, groupCodes, remark, curUserBrief());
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

        // 有组合的表不写工业化组记录：工业化线由组合承载，派的是组合。
        // 但仍要把表推到开发中，否则它会留在审核待派发池里。
        if (sysReqComboMapper.countCombosByFile(fileId) > 0)
        {
            groups.removeIf(g -> g == DevGroupEnum.INDUSTRIAL);
            if (groups.isEmpty())
            {
                return advanceStatusOnly(fileId, remark);
            }
        }

        String versionId = currentVersionId(fileId);

        // 4. 同一组 + 同一版本不可重复派发；已关闭的照样拦 —— 关闭就是这条线路的终点
        for (DevGroupEnum group : groups)
        {
            FileAssign existing = findGroupAssign(fileId, versionId, group.getCode());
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

        // 5. 状态处理：40 已归档 → 50 开发中；已是 50 保持不动；60 已完成拒绝派发
        String currentStatus = fileReqFlowService.getStatus(fileId);
        if (ReqStatusEnum.FINISHED.getCode().equals(currentStatus))
        {
            return AjaxResult.error("该需求开发已全部完成，如需重新开启线路请走「临时派单」");
        }
        if (ReqStatusEnum.ARCHIVED.getCode().equals(currentStatus))
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ASSIGN, remark);
            if (!isSuccess(flowResult))
            {
                return flowResult;
            }
        }
        else if (!ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，不可派发（仅「已归档」或「开发中」可派发）");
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
            assign.setAssignLevel(LEVEL_GROUP);
            // 组级派发无上级记录
            assign.setParentAssignId(null);
            assign.setAssignBy(SecurityUtils.getUsername());
            assign.setAssignByName(currentNickName());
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
        return AjaxResult.success("已派发到「" + String.join("」「", assignedLabels) + "」");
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
    private void autoOpenLine(String fileId, String versionId, DevGroupEnum group,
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
            staffAssign.setAssignLevel(LEVEL_STAFF);
            staffAssign.setParentAssignId(groupAssign.getAssignId());
            staffAssign.setAssignBy(SecurityUtils.getUsername());
            staffAssign.setAssignByName(currentNickName());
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
                process.setStatus(PROCESS_NOT_STARTED);
                // 不指定人：组内任何成员都能认领完成
                process.setDevUserId(null);
                process.setDevUserName(null);
                process.setCreateBy(SecurityUtils.getUsername());
                processes.add(process);
            }
            fileDevProcessMapper.batchInsertFileDevProcess(processes);
        }
    }

    /** 这条线是否自助式（不需要派人 / 验收）：所属组的 requiresStaff() 为 false */
    private boolean isSelfServiceLine(FileDevProcess process)
    {
        DevGroupEnum group = groupOfLine(DevLineEnum.of(process.getLineType()));
        return group != null && !group.requiresStaff();
    }

    /** 未指定人的过程能否由当前用户认领：必须是其所在组的过程 */
    private boolean canClaimProcess(FileDevProcess process)
    {
        if (SecurityUtils.isAdmin())
        {
            return true;
        }
        DevGroupEnum group = groupOfLine(DevLineEnum.of(process.getLineType()));
        return group != null && group.getMemberRole() != null
                && SecurityUtils.hasRole(group.getMemberRole());
    }

    /** 当前用户所属的组（按成员角色），用于认领自助式组的过程 */
    private List<String> myMemberGroupCodes()
    {
        List<String> codes = new ArrayList<>();
        for (DevGroupEnum group : DevGroupEnum.values())
        {
            if (group.getMemberRole() != null && SecurityUtils.hasRole(group.getMemberRole()))
            {
                codes.add(group.getCode());
            }
        }
        log.info("[AssignSvc] myMemberGroupCodes（我作为「成员」所在的组，用于认领无人过程）={}", codes);
        return codes;
    }

    /* ================================================================
       查询
       ================================================================ */

    @Override
    public List<SysUser> listDevUsers(String groupCode)
    {
        log.info("[AssignSvc] listDevUsers 入参 groupCode={} 用户={}", groupCode, curUserBrief());
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        if (group == null)
        {
            log.warn("[AssignSvc] listDevUsers 组编码无法识别，返回空：{}", groupCode);
            return new ArrayList<>();
        }
        // 开发组是中间层，它自己没有支线、也不直接派人 —— 派人发生在子组那一层
        if (!group.subGroups().isEmpty())
        {
            log.warn("[AssignSvc] listDevUsers 「{}」是中间层（有子组），不直接派人，返回空", group.getLabel());
            return new ArrayList<>();
        }
        // 组权限：查权限用 dispatcherRole（派发人员角色），取人用 memberRole（成员角色）
        boolean isAdmin = SecurityUtils.isAdmin();
        boolean hasRole = SecurityUtils.hasRole(group.getDispatcherRole());
        log.info("[AssignSvc] listDevUsers 权限：isAdmin={} hasRole({})={}",
                isAdmin, group.getDispatcherRole(), hasRole);
        if (!isAdmin && !hasRole)
        {
            log.warn("[AssignSvc] listDevUsers 无「{}」派发人员权限，返回空", group.getLabel());
            return new ArrayList<>();
        }
        String memberRole = group.getMemberRole();
        if (memberRole == null)
        {
            log.warn("[AssignSvc] listDevUsers 「{}」没有成员角色，取不到人，返回空", group.getLabel());
            return new ArrayList<>();
        }
        List<SysUser> users = fileAssignMapper.selectUsersByRoleKey(memberRole);
        log.info("[AssignSvc] listDevUsers 按成员角色「{}」取到 {} 条：{}",
                memberRole, users == null ? 0 : users.size(), briefUsers(users));
        // 过滤 null 元素，避免前端读取时报错
        if (users != null)
        {
            users.removeIf(u -> u == null);
        }
        return users;
    }

    @Override
    public List<FileDevProcess> listProcesses(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return new ArrayList<>();
        }
        return fileDevProcessMapper.selectByFileId(fileId);
    }

    @Override
    public List<MyTaskVo> listMyTasks(String status)
    {
        Long userId = SecurityUtils.getUserId();
        log.info("[AssignSvc] listMyTasks status={} userId={} 用户={}", status, userId, curUserBrief());
        if (userId == null)
        {
            log.warn("[AssignSvc] listMyTasks 取不到当前用户ID，返回空");
            return new ArrayList<>();
        }
        // 除派给本人的过程外，一并带上「未指定人、属于我所在组」的过程
        List<MyTaskVo> rows = fileDevProcessMapper.selectMyTasks(userId, status, myMemberGroupCodes());
        log.info("[AssignSvc] listMyTasks 查到 {} 条（status={}）", rows == null ? 0 : rows.size(), status);
        return rows;
    }

    /**
     * 「我的任务」页的派发人员待办，按当前用户的派发人员角色汇总。
     * <p>
     * 返回 key：pendingAssign（待派人）、pendingSubAssign（恒为空集合）、
     * reassignable（可换人的线）、reworkableSystem / reworkableIndustrial（可返工的任务，
     * 按组分开 —— 两张表字段与判定条件差异大，混在一个数组里会互相牵制）、
     * reworkable（两组合并，保留给其它调用方过渡）、myGroups。
     */
    @Override
    public Map<String, Object> listMyDispatcherTasks()
    {
        List<DevAssignVo> pendingAssign = new ArrayList<>();
        List<DevAssignVo> pendingSubAssign = new ArrayList<>();
        // 已派人、还能换人的线
        List<DevAssignVo> reassignable = new ArrayList<>();
        // 可返工的任务，按组分开
        List<DevAssignVo> reworkableSystem = new ArrayList<>();
        List<DevAssignVo> reworkableIndustrial = new ArrayList<>();
        boolean isAdmin = SecurityUtils.isAdmin();
        log.info("[AssignSvc] listMyDispatcherTasks 开始，当前用户：{}", curUserBrief());

        for (DevGroupEnum group : DevGroupEnum.values())
        {
            boolean hasRole = SecurityUtils.hasRole(group.getDispatcherRole());
            log.info("[AssignSvc]   检查组 {}（{}）需要角色 {} → hasRole={} isAdmin={}",
                    group.getCode(), group.getLabel(), group.getDispatcherRole(), hasRole, isAdmin);
            if (!isAdmin && !hasRole)
            {
                continue;
            }
            if (group.subGroups().isEmpty())
            {
                // 自助式的组（数据组）不需要派人，不进「待派人」
                if (group.requiresStaff())
                {
                    List<DevAssignVo> rows = fileAssignMapper.selectPendingStaffGroups(group.getCode());
                    log.info("[AssignSvc]     {} requiresStaff=true → 待派人 {} 条：{}",
                            group.getCode(), rows == null ? 0 : rows.size(), rows);
                    pendingAssign.addAll(rows);

                    /*
                     * 可换人的行：系统线按项目派发（一次 N 张表 → N 道同编码工序），
                     * 走任务级查询，一行 = 一个任务；工业化线一表一派，仍按工序列。
                     */
                    List<DevAssignVo> reassignRows;
                    if (DevGroupEnum.SYSTEM.getCode().equals(group.getCode()))
                    {
                        reassignRows = fileAssignMapper.selectReassignableTasks(group.getCode());
                    }
                    else
                    {
                        reassignRows = fileAssignMapper.selectReassignableStaffLines(
                                DevGroupEnum.lineCodesOf(group.getCode()));
                    }
                    if (reassignRows != null)
                    {
                        for (DevAssignVo r : reassignRows)
                        {
                            r.setGroupCode(group.getCode());
                        }
                    }
                    log.info("[AssignSvc]     {} 可更换人员的线 {} 条：{}",
                            group.getCode(), reassignRows == null ? 0 : reassignRows.size(), reassignRows);
                    reassignable.addAll(reassignRows);

                    /*
                     * 可返工的任务：按组各自查。
                     *   系统组：已结单且有工序；
                     *   工业化组：进度不限，至少一道工序已完成即可逐道回溯。
                     */
                    if (DevGroupEnum.SYSTEM.getCode().equals(group.getCode()))
                    {
                        List<DevAssignVo> reworkTaskRows =
                                fileAssignMapper.selectReworkableTasks(group.getCode());
                        if (reworkTaskRows != null)
                        {
                            for (DevAssignVo r : reworkTaskRows)
                            {
                                r.setGroupCode(group.getCode());
                            }
                            reworkableSystem.addAll(reworkTaskRows);
                        }
                        log.info("[AssignSvc]     {} 可返工的任务 {} 条",
                                group.getCode(), reworkTaskRows == null ? 0 : reworkTaskRows.size());
                    }
                    else
                    {
                        List<DevAssignVo> reworkTaskRows =
                                fileAssignMapper.selectReworkableTasksByGroup(group.getCode());
                        if (reworkTaskRows != null)
                        {
                            for (DevAssignVo r : reworkTaskRows)
                            {
                                r.setGroupCode(group.getCode());
                            }
                            reworkableIndustrial.addAll(reworkTaskRows);
                        }
                        log.info("[AssignSvc]     {} 可返工的任务（含未结单）{} 条",
                                group.getCode(), reworkTaskRows == null ? 0 : reworkTaskRows.size());
                    }
                }
                else
                {
                    log.info("[AssignSvc]     {} requiresStaff=false（自助式），不进待派人", group.getCode());
                }
            }
            else
            {
                // 中间层组（有子组）不参与派人汇总，正常不会进入本分支
                log.warn("[AssignSvc] 组 {} 竟有子组 —— 去掉开发组层后不应发生", group.getCode());
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("pendingAssign", pendingAssign);
        result.put("pendingSubAssign", pendingSubAssign);
        // 当前用户实际管辖的叶子组（派发人员身份）—— 前端用它把「开发组」固定下来
        result.put("reassignable", reassignable);
        result.put("reworkableSystem", reworkableSystem);
        result.put("reworkableIndustrial", reworkableIndustrial);
        // 过渡：仍给一份合并结果，避免其它调用方立刻挂掉
        List<DevAssignVo> merged = new ArrayList<>(reworkableSystem);
        merged.addAll(reworkableIndustrial);
        result.put("reworkable", merged);
        result.put("myGroups", myLeafGroups(isAdmin));
        log.info("[AssignSvc] listMyDispatcherTasks 汇总：待派人={} 可返工（系统/工业化）={}/{}",
                pendingAssign.size(), reworkableSystem.size(), reworkableIndustrial.size());
        return result;
    }

    /**
     * 当前用户实际管辖的叶子组（派发人员身份），供前端固定派人弹窗的可选组。
     *
     * @param isAdmin 管理员列出全部可派人的组
     * @return [{groupCode, groupLabel}, ...]
     */
    private List<Map<String, String>> myLeafGroups(boolean isAdmin)
    {
        List<Map<String, String>> groups = new ArrayList<>();
        for (DevGroupEnum group : DevGroupEnum.values())
        {
            // 只要「需要派人」的叶子组
            if (!group.subGroups().isEmpty() || !group.requiresStaff())
            {
                continue;
            }
            if (!isAdmin && !SecurityUtils.hasRole(group.getDispatcherRole()))
            {
                continue;
            }
            Map<String, String> item = new HashMap<>();
            item.put("groupCode", group.getCode());
            item.put("groupLabel", group.getLabel());
            groups.add(item);
        }
        log.info("[AssignSvc] myLeafGroups（我管的可派人的叶子组）isAdmin={} → {}", isAdmin, groups);
        return groups;
    }

    @Override
    public List<FileAssign> listByFileId(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return java.util.Collections.emptyList();
        }
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        return fileAssignMapper.selectFileAssignList(query);
    }

    /* ================================================================
       开发人员：提交过程完成
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark)
    {
        log.info("[AssignSvc] completeProcess 入参 processId={} remark={} 附件={} 用户={}",
                processId, remark, attachFile == null ? "无" : attachFile.getOriginalFilename(), curUserBrief());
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
            if (!canClaimProcess(process))
            {
                return AjaxResult.error("只能完成本组的过程");
            }
        }
        else if (!SecurityUtils.getUserId().equals(process.getDevUserId()))
        {
            return AjaxResult.error("只能完成派给本人的过程");
        }
        // 只有「未开始」能提交；已提交的应当等验收，已完成的不用再动
        if (!PROCESS_NOT_STARTED.equals(process.getStatus()))
        {
            return AjaxResult.error(isSelfServiceLine(process)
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
        boolean selfService = isSelfServiceLine(process);
        int rows;
        if (selfService)
        {
            rows = fileDevProcessMapper.markProcessFinishedDirectly(processId,
                    SecurityUtils.getUserId(), currentNickName(), attachPath, attachName, remark);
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
                    task.getProjectName(), currentNickName());
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 验收通知写入失败 processId={}", process.getProcessId(), e);
        }
    }

    /** 某任务下的全部工序（复用 fileDevProcessMapper.selectByTaskId） */
    @Override
    public java.util.List<FileDevProcess> listProcessesByTask(Long taskId)
    {
        if (taskId == null)
        {
            return new java.util.ArrayList<>();
        }
        java.util.List<FileDevProcess> rows = fileDevProcessMapper.selectByTaskId(taskId);
        return rows == null ? new java.util.ArrayList<>() : rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult verifyProcess(String processId, boolean pass, String remark)
    {
        log.info("[AssignSvc] verifyProcess 入参 processId={} pass={} remark={} 用户={}",
                processId, pass, remark, curUserBrief());
        if (StringUtils.isEmpty(processId))
        {
            return AjaxResult.error("过程ID不能为空");
        }
        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("过程不存在");
        }
        if (!PROCESS_PENDING_VERIFY.equals(process.getStatus()))
        {
            return AjaxResult.error("该过程不在「待验收」状态，无需验收");
        }

        // 权限：该支线所属组的派发人员（或管理员）
        DevLineEnum line = DevLineEnum.of(process.getLineType());
        if (line == null)
        {
            return AjaxResult.error("过程记录的支线无效：" + process.getLineType());
        }
        DevGroupEnum group = groupOfLine(line);
        if (group == null)
        {
            return AjaxResult.error("支线「" + line.getLabel() + "」没有对应的组");
        }
        // 自助式的组（数据组）不需要验收：组内成员点完成即结束
        if (!group.requiresStaff())
        {
            return AjaxResult.error("「" + group.getLabel() + "」的线不需要验收 —— 组内成员点完成即结束");
        }
        AjaxResult permCheck = checkDispatcherPermission(group);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 通过 → '2' 已完成；不通过 → '0' 退回未开始，开发人员可重新提交
        String targetStatus = pass ? PROCESS_FINISHED : PROCESS_NOT_STARTED;
        int rows;
        if (process.getTaskId() != null)
        {
            // 同批次一起验收：一次派发为每张表各建一道工序，派发人员只看到一个条目
            rows = fileDevProcessMapper.markProcessVerifiedByScope(process.getTaskId(),
                    process.getLineType(), process.getProcessCode(), targetStatus,
                    SecurityUtils.getUsername(), currentNickName(), remark);
        }
        else
        {
            rows = fileDevProcessMapper.markProcessVerified(processId, targetStatus,
                    SecurityUtils.getUsername(), currentNickName(), remark);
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
    private void advanceTaskIfProcessesDone(FileDevProcess process)
    {
        Long taskId = process.getTaskId();
        if (taskId == null)
        {
            // 没有所属任务的工序（数据组的线、过渡期的老记录）不参与任务流转
            return;
        }
        recalcTaskClose(taskId);
    }

    @Override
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
         * 预期工序数 = 关联表数 × 支线工序定义数；
         * 只看「未完结 = 0」会把「工业化线只派了前半段」误判为可结单。
         */
        int tableCount = sysDevTaskMapper.countFilesByTaskId(taskId);
        if (tableCount <= 0)
        {
            // 无关联表（无需求表的临时任务）退回按单表算
            tableCount = 1;
        }
        int expected = tableCount * line.getProcesses().size();
        int finished = sysDevTaskMapper.countFinishedByTaskIdAndLine(taskId, task.getLineType());
        if (finished < expected)
        {
            log.info("[AssignSvc] 任务 {} 的支线「{}」预期 {} 道工序（{} 表 × {} 道），已完结 {} 道，暂不结单",
                    taskId, line.getLabel(), expected, tableCount, line.getProcesses().size(), finished);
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
            if (r != null && !isSuccess(r))
            {
                log.warn("[AssignSvc] 任务 {} 结单后需求表 {} 收口失败：{}", taskId, fid, r.get("msg"));
            }
        }
        log.info("[AssignSvc] 任务 {} 结单后已逐张收口需求表 {} 张：{}", taskId, fileIds.size(), fileIds);
    }

    /* ================================================================
       更换开发人员
       ================================================================ */

    /**
     * 更换一条线上的人员：原地更新派发记录，并把未开始的过程改派给新人。
     * <p>
     * 派发记录与过程记录都保留，已提交 / 已完成的过程仍记在原人员名下。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reassignStaff(String assignId, Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reassignStaff 更换开发人员 开始 =====");
        log.info("[AssignSvc] 入参 assignId={} newDevUserId={} remark={}", assignId, newDevUserId, remark);
        log.info("[AssignSvc] 当前用户：{}", curUserBrief());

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
        if (!LEVEL_STAFF.equals(assign.getAssignLevel()))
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
        AjaxResult permCheck = checkDispatcherPermission(group);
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
            if (PROCESS_NOT_STARTED.equals(p.getStatus()))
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
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reworkLine(String assignId, String fromProcessId, Long newDevUserId, String remark)
    {
        log.info("[AssignSvc] ===== reworkLine 临时派单（返工）开始 =====");
        log.info("[AssignSvc] 入参 assignId={} fromProcessId={} newDevUserId={} remark={}",
                assignId, fromProcessId, newDevUserId, remark);
        log.info("[AssignSvc] 当前用户：{}", curUserBrief());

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
        if (!LEVEL_STAFF.equals(origin.getAssignLevel()) && !LEVEL_REWORK.equals(origin.getAssignLevel()))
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
        AjaxResult permCheck = checkDispatcherPermission(group);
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
            if (!PROCESS_FINISHED.equals(p.getStatus()))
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
        FileAssign groupAssign = findGroupAssign(origin.getFileId(), origin.getVersionId(), group.getCode());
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
        rework.setAssignLevel(LEVEL_REWORK);
        rework.setParentAssignId(groupAssign == null ? origin.getParentAssignId() : groupAssign.getAssignId());
        rework.setTempAssignId(batchId);
        rework.setAssignBy(SecurityUtils.getUsername());
        rework.setAssignByName(currentNickName());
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
                p.setStatus(PROCESS_FINISHED);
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
                p.setStatus(PROCESS_NOT_STARTED);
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
            if (!isSuccess(flowResult))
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
     * 标记当前事务只能回滚。
     * <p>
     * {@code @Transactional} 只在抛异常时回滚，方法以 {@code AjaxResult.error} 正常返回时
     * 已执行的写操作会被提交；多张表循环中途失败时用它避免留下半成品。
     */
    private void markRollbackOnly()
    {
        try
        {
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 标记回滚失败（可能不在事务中）：{}", e.getMessage());
        }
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
    @Override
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
        AjaxResult permCheck = checkDispatcherPermission(group);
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
                if (!isSuccess(flowResult))
                {
                    // 正常 return 不会触发回滚，显式标记，避免已改的表被提交
                    markRollbackOnly();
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
            markRollbackOnly();
            return AjaxResult.error("工序已被其他操作改动，请刷新后重试");
        }
        if (rebuiltRows == 0)
        {
            markRollbackOnly();
            return AjaxResult.error("没有需要重做的工序");
        }
        int resetRows = rebuiltRows;

        // 任务回到进行中
        int reopenRows = sysDevTaskMapper.reopenTask(taskId, SecurityUtils.getUsername(),
                devUser.getUserId(), devUser.getUserName(), devUser.getNickName());
        if (reopenRows == 0)
        {
            markRollbackOnly();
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

    @Override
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
        AjaxResult permCheck = checkDispatcherPermission(group);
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
            boolean reworkable = PROCESS_FINISHED.equals(p.getStatus())
                    || (PROCESS_VOID.equals(p.getStatus()) && isNotApplicable(p));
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
            markRollbackOnly();
            return AjaxResult.error("工序已被其他操作改动，请刷新后重试");
        }
        if (rebuiltRows == 0)
        {
            markRollbackOnly();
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
                markRollbackOnly();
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
                    if (!isSuccess(flow))
                    {
                        markRollbackOnly();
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
            p.setStatus(PROCESS_NOT_STARTED);
            p.setDevUserId(devUser.getUserId());
            p.setDevUserName(devUser.getUserName());
            p.setCreateBy(SecurityUtils.getUsername());
            rebuilt.add(p);
        }
        fileDevProcessMapper.batchInsertFileDevProcess(rebuilt);
        log.info("[AssignSvc]   返工重建：任务 {} 第 {} 道「{}」→ {}，覆盖 {} 张表",
                task.getTaskNo(), fromSeq, fromName, devUser.getNickName(), rebuilt.size());
        return rebuilt.size();
    }

    /** 在支线定义里按编码找工序；找不到返回 null */
    private DevLineEnum.ProcessDef findProcessDef(DevLineEnum line, String processCode)
    {
        if (line == null || processCode == null)
        {
            return null;
        }
        for (DevLineEnum.ProcessDef d : line.getProcesses())
        {
            if (processCode.equals(d.getCode()))
            {
                return d;
            }
        }
        return null;
    }

    /* ================================================================
       关闭派发
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult closePendingDispatch(String assignId, String remark)
    {
        log.info("[AssignSvc] ===== closePendingDispatch 关闭派发开始 ===== assignId={} 用户={}",
                assignId, curUserBrief());
        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录不能为空");
        }
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            return AjaxResult.error("派发记录不存在，请刷新后重试");
        }
        if (!LEVEL_GROUP.equals(assign.getAssignLevel()))
        {
            return AjaxResult.error("只能关闭组级派发");
        }
        if ("1".equals(assign.getCloseFlag()))
        {
            return AjaxResult.error("本次派发已关闭，请刷新列表");
        }
        DevGroupEnum group = DevGroupEnum.of(assign.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + assign.getGroupCode());
        }
        // 权限：本组的派发人员，或管理员
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole()))
        {
            return AjaxResult.error("你不是「" + group.getLabel() + "」的派发人员，不能关闭该派发");
        }

        /*
         * 关闭的作用范围：
         * 系统组待分派按项目聚合显示，一行代表项目下的多张表，
         * 所以按项目展开；其余组一行就是一张表。
         */
        FileManage head = fileManageMapper.selectFileManageById(assign.getFileId());
        List<String> fileIds = new ArrayList<>();
        if (head != null && DevGroupEnum.SYSTEM.getCode().equals(assign.getGroupCode())
                && StringUtils.isNotEmpty(head.getProjectId()))
        {
            fileIds = fileAssignMapper.selectFileIdsByProjectId(head.getProjectId());
        }
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds.add(assign.getFileId());
        }

        // 已建任务的不能关 —— 工作已经开始，应该结单或作废工序，而不是撤回派发
        for (String fid : fileIds)
        {
            if (sysDevTaskMapper.countTaskByFileAndGroup(fid, assign.getGroupCode()) > 0)
            {
                FileManage f = fileManageMapper.selectFileManageById(fid);
                String name = (f == null || StringUtils.isEmpty(f.getFileName())) ? fid : f.getFileName();
                return AjaxResult.error("该需求已建任务，请用终止");
            }
        }

        String closeBy = SecurityUtils.getUsername();
        String closeByName = currentNickName();
        int closed = 0;
        int reverted = 0;
        for (String fid : fileIds)
        {
            // 该表在该组名下所有未关闭的组级记录一起关（可能有历史重复派发）
            FileAssign query = new FileAssign();
            query.setFileId(fid);
            query.setGroupCode(assign.getGroupCode());
            query.setAssignLevel(LEVEL_GROUP);
            List<FileAssign> rows = fileAssignMapper.selectFileAssignList(query);
            int closedOfFile = 0;
            if (rows != null)
            {
                for (FileAssign r : rows)
                {
                    if ("1".equals(r.getCloseFlag()))
                    {
                        continue;
                    }
                    /*
                     * 老体系（v1）的派发不建任务，派到人会写 staff 线。
                     * 有 staff / rework 线说明工作已经分下去了，不允许关闭。
                     * 新体系没有 staff 线，由外层 countTaskByFileAndGroup 拦。
                     */
                    List<FileAssign> lines = fileAssignMapper.selectLineAssigns(fid, r.getAssignId());
                    if (lines != null && !lines.isEmpty())
                    {
                        markRollbackOnly();
                        return AjaxResult.error("该派发下有工序在进行中");
                    }
                    closedOfFile += fileAssignMapper.closeGroupAssign(r.getAssignId(),
                            closeBy, closeByName, remark);
                }
            }
            if (closedOfFile == 0)
            {
                continue;
            }
            closed += closedOfFile;

            /*
             * 该表已无其他未关闭的组级派发 → 退回「已归档」，
             * 否则保持「开发中」（还有别的组在做）。
             */
            String logRemark = group.getLabel() + "：本次派发作废"
                    + (StringUtils.isEmpty(remark) ? "" : "；原因：" + remark);
            boolean revertedThis = false;
            if (fileAssignMapper.countOpenGroupAssignByFile(fid, null) == 0
                    && ReqStatusEnum.DEVELOPING.getCode().equals(fileReqFlowService.getStatus(fid)))
            {
                // changeStatus 内部会写一条 close_assign 日志（含前后状态），不重复写
                AjaxResult flowResult = fileReqFlowService.changeStatus(fid,
                        ReqActionEnum.CLOSE_ASSIGN, logRemark);
                if (!isSuccess(flowResult))
                {
                    markRollbackOnly();
                    return flowResult;
                }
                reverted++;
                revertedThis = true;
            }

            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (!revertedThis && fm != null)
            {
                // 没有回退（还有别的组在做）：状态没变，只记本次派发作废
                fileOperLogService.insertFileOperLog(fm, ReqActionEnum.CLOSE_ASSIGN.getOperType(),
                        null, null, logRemark, null, null);
            }
        }

        if (closed == 0)
        {
            return AjaxResult.error("没有可关闭的派发记录，请刷新后重试");
        }
        log.info("[AssignSvc]   已关闭 {} 条组级派发，涉及 {} 张表，{} 张退回已归档",
                closed, fileIds.size(), reverted);
        return AjaxResult.success("已关闭「" + group.getLabel() + "」的派发");
    }

    /*终止本线（关闭派发 / 结束本线 二合一）*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult terminateLine(String assignId, String lineType, String remark)
    {
        log.info("[AssignSvc] ===== terminateLine 终止本线开始 ===== assignId={} lineType={} 用户={}",
                assignId, lineType, curUserBrief());
        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录不能为空");
        }
        /*
         * 无需求表任务：待分派列表用 'TASK:<taskId>' 作为合成身份。
         * 这类任务没有组级派发记录，终止只能直接作用在任务上。
         */
        if (assignId.startsWith(TASK_ID_PREFIX))
        {
            return terminateNoFileTask(assignId.substring(TASK_ID_PREFIX.length()), lineType, remark);
        }
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            return AjaxResult.error("派发记录不存在，请刷新后重试");
        }
        if (!LEVEL_GROUP.equals(assign.getAssignLevel()))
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

        List<String> fileIds = resolveAssignFileIds(assign);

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
             */
            int openTasks = sysDevTaskMapper.countUnfinishedTaskByFileAndGroup(fid, assign.getGroupCode());
            if (openTasks <= 0)
            {
                int[] stats = new int[2];
                AjaxResult r = closeOfFile(fid, assign.getGroupCode(), remark, stats);
                if (!isSuccess(r))
                {
                    markRollbackOnly();
                    return r;
                }
                closed += stats[0];
                reverted += stats[1];
            }
            else
            {
                List<com.ruoyi.file.domain.SysDevTask> hits =
                        findOpenTasksOfGroup(fid, assign.getGroupCode(), lineType);
                if (hits.isEmpty())
                {
                    markRollbackOnly();
                    return AjaxResult.error(StringUtils.isEmpty(lineType)
                            ? "本组有多条支线在做，请到逐工序页面终止"
                            : "这条线没有进行中的任务");
                }
                if (hits.size() > 1)
                {
                    markRollbackOnly();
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
                if (!isSuccess(r))
                {
                    markRollbackOnly();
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
        if (TASK_CLOSED.equals(task.getTaskStatus()))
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
        if (!isSuccess(r))
        {
            markRollbackOnly();
            return r;
        }
        log.info("[AssignSvc]   无表任务 {} 终止：补建不适用工序 {} 道", task.getTaskNo(), stats[0]);
        return AjaxResult.success("已终止");
    }

    /** 这道工序是否被派发人员标记为「不适用」（结束本线时跳过的后续工序） */
    private boolean isNotApplicable(FileDevProcess p)
    {
        return p != null && p.getDevRemark() != null && p.getDevRemark().startsWith(NOT_APPLICABLE_MARK);
    }

    /** 组级派发的作用范围：系统组按项目展开成多张表，其余组就是一张 */
    private List<String> resolveAssignFileIds(FileAssign assign)
    {
        FileManage head = fileManageMapper.selectFileManageById(assign.getFileId());
        List<String> fileIds = new ArrayList<>();
        if (head != null && DevGroupEnum.SYSTEM.getCode().equals(assign.getGroupCode())
                && StringUtils.isNotEmpty(head.getProjectId()))
        {
            fileIds = fileAssignMapper.selectFileIdsByProjectId(head.getProjectId());
        }
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new ArrayList<>();
            fileIds.add(assign.getFileId());
        }
        return fileIds;
    }

    /**
     * 关闭一张表在本组名下的全部未关闭组级派发（无工序的路径）。
     *
     * @param stats 出参：stats[0] = 关闭的记录数，stats[1] = 是否退回已归档（0/1）
     * @return 成功返回 success；需要中断时返回错误结果
     */
    private AjaxResult closeOfFile(String fileId, String groupCode, String remark, int[] stats)
    {
        String closeBy = SecurityUtils.getUsername();
        String closeByName = currentNickName();
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        query.setGroupCode(groupCode);
        query.setAssignLevel(LEVEL_GROUP);
        List<FileAssign> rows = fileAssignMapper.selectFileAssignList(query);
        int closedOfFile = 0;
        if (rows != null)
        {
            for (FileAssign r : rows)
            {
                if ("1".equals(r.getCloseFlag()))
                {
                    continue;
                }
                /* 老体系（v1）派到人会写 staff 线；已有人接手就不能关闭 */
                List<FileAssign> lines = fileAssignMapper.selectLineAssigns(fileId, r.getAssignId());
                if (lines != null && !lines.isEmpty())
                {
                    return AjaxResult.error("该派发已有人接手");
                }
                closedOfFile += fileAssignMapper.closeGroupAssign(r.getAssignId(),
                        closeBy, closeByName, remark);
            }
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
            if (!isSuccess(flowResult))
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
     * 结束一张表在本组某条支线上的任务：把尚未派出的工序补建。
     * @param stats stats[0] = 补建的工序数
     * @return 成功返回 success
     */
    private AjaxResult endLineOfTask(com.ruoyi.file.domain.SysDevTask task,
                                     String remark, int[] stats)
    {
        if (TASK_CLOSED.equals(task.getTaskStatus()))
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
        String beforeSnapshot = buildTerminateSnapshot(task, remark, false);
        List<FileDevProcess> existing = fileDevProcessMapper.selectByTaskId(taskId);
        if (existing == null || existing.isEmpty())
        {
            return AjaxResult.error("任务还没有工序记录");
        }
        // 只允许在「本段工作已收口」时结束：不能绕过验收
        for (FileDevProcess p : existing)
        {
            String name = StringUtils.isEmpty(p.getProcessName()) ? p.getProcessCode() : p.getProcessName();
            if (PROCESS_NOT_STARTED.equals(p.getStatus()))
            {
                return AjaxResult.error("工序「" + name + "」还在进行中");
            }
            if (PROCESS_PENDING_VERIFY.equals(p.getStatus()))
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

        String mark = NOT_APPLICABLE_MARK + "派发人员终止本线"
                + (StringUtils.isEmpty(remark) ? "" : "：" + remark);
        List<FileDevProcess> created = new ArrayList<>();
        List<DevLineEnum.ProcessDef> defs = line.getProcesses();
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
                np.setStatus(PROCESS_VOID);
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
            advanceTaskIfProcessesDone(existing.get(0));
            // 上次可能因中途失败停在 20，本次结单成功也要留下记录
            writeTerminateLog(task, beforeSnapshot, remark);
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
        advanceTaskIfProcessesDone(created.get(0));
        writeTerminateLog(task, beforeSnapshot, remark);
        return AjaxResult.success();
    }

    /**
     * 终止本线的快照，供详情页「修改记录」展示。
     * <p>
     * 只放终止这件事相关的字段，与编辑日志的快照格式保持同类：
     * taskStatus 体现 20 → 40，terminateReason 体现原因。
     * 不取 fileIds：无表任务没有关联表，取也只会是 NOFILE 占位。
     *
     * @param task     任务
     * @param remark   终止原因
     * @param isAfter  true = 终止后的快照，false = 终止前
     * @return JSON 字符串
     */
    private String buildTerminateSnapshot(com.ruoyi.file.domain.SysDevTask task, String remark, boolean isAfter)
    {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("taskNo", task == null ? null : task.getTaskNo());
        m.put("taskStatus", isAfter ? TASK_CLOSED
                : (task == null ? null : task.getTaskStatus()));
        m.put("terminateReason", isAfter
                ? (StringUtils.isEmpty(remark) ? "（未填）" : remark) : null);
        return cn.hutool.json.JSONUtil.toJsonStr(m);
    }

    /**
     * 终止成功后写一条变更日志。
     * <p>
     * 有表任务终止本来就不写这个表（靠 end_line 业务日志留痕），
     * 无表任务没有需求表可挂业务日志，所以两类都补上，让详情页可追溯。
     * 写失败不影响终止本身：日志是辅助信息，不应回滚已完成的业务操作。
     */
    private void writeTerminateLog(com.ruoyi.file.domain.SysDevTask task, String beforeSnapshot, String remark)
    {
        if (task == null || task.getTaskId() == null)
        {
            return;
        }
        try
        {
            com.ruoyi.file.domain.SysDevTaskChangeLog changeLog =
                    new com.ruoyi.file.domain.SysDevTaskChangeLog();
            changeLog.setTaskId(task.getTaskId());
            changeLog.setTaskNo(task.getTaskNo());
            changeLog.setChangeType("terminate");
            changeLog.setBeforeJson(beforeSnapshot);
            changeLog.setAfterJson(buildTerminateSnapshot(task, remark, true));
            changeLog.setChangedBy(SecurityUtils.getUsername());
            sysDevTaskChangeLogMapper.insert(changeLog);
            log.info("[AssignSvc] 任务 {} 终止日志已写入", task.getTaskNo());
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 任务 {} 终止日志写入失败，不影响终止结果", task.getTaskNo(), e);
        }
    }

    /**
     * 在「这份需求 + 这个组」下找一个未结单任务。
     */
    /**
     * 在「这份需求 + 这个组」下找未结单任务，返回全部命中项。
     * <p>
     * 传 {@code lineType} 时按该支线查，并校验该支线确实属于本组 ——
     * 否则持本组派发权限的人可以传别组的支线编码，把别组的任务结掉。
     * 不传时在该组名下的全部支线里找。
     * <p>
     * 返回列表而非单个：同一表同支线理论上只应有一条未结单任务，
     * 但历史返工重开可能造出两条，此时必须让调用方报错而不是随手挑一条。
     */
    private List<com.ruoyi.file.domain.SysDevTask> findOpenTasksOfGroup(String fileId, String groupCode,
                                                                       String lineType)
    {
        List<com.ruoyi.file.domain.SysDevTask> hits = new ArrayList<>();
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        List<DevLineEnum> lines = new ArrayList<>();
        if (group != null)
        {
            lines.addAll(DevLineEnum.linesOfRole(group.getMemberRole()));
        }
        if (StringUtils.isNotEmpty(lineType))
        {
            // 支线必须属于本组，否则视为越权
            boolean owned = false;
            for (DevLineEnum l : lines)
            {
                if (l.getCode().equals(lineType))
                {
                    owned = true;
                    break;
                }
            }
            if (!owned)
            {
                return hits;
            }
            hits.addAll(openTasksOf(fileId, lineType));
            return hits;
        }
        for (DevLineEnum l : lines)
        {
            hits.addAll(openTasksOf(fileId, l.getCode()));
        }
        return hits;
    }

    /** 某表在某支线上的全部未结单任务（可能多于一条） */
    private List<com.ruoyi.file.domain.SysDevTask> openTasksOf(String fileId, String lineType)
    {
        List<com.ruoyi.file.domain.SysDevTask> rows =
                sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
        List<com.ruoyi.file.domain.SysDevTask> result = new ArrayList<>();
        if (rows != null)
        {
            for (com.ruoyi.file.domain.SysDevTask t : rows)
            {
                if (!TASK_CLOSED.equals(t.getTaskStatus()))
                {
                    result.add(t);
                }
            }
        }
        return result;
    }

   /* ================================================================
       报告汇总视图
      ================================================================ */

  /**
   * 汇总一个需求下所有线的过程与附件；传入 taskId 时只汇总该任务。
   */
  @Override
  public ReqReportVo getReqReport(String fileId, String taskId)
  {
      log.info("[AssignSvc] getReqReport fileId={} 用户={}", fileId, curUserBrief());
      if (StringUtils.isEmpty(fileId))
      {
          return null;
      }
      FileManage fm = fileManageMapper.selectFileManageById(fileId);
      if (fm == null)
      {
          log.warn("[AssignSvc] getReqReport 需求不存在：{}", fileId);
          return null;
      }

      ReqReportVo vo = new ReqReportVo();
      vo.setFileId(fileId);
      vo.setFileName(fm.getFileName());
      vo.setReqCode(fm.getReqCode());
      vo.setProjectName(fm.getProjectName());
      vo.setCurrentPath(fm.getCurrentPath());
      vo.setAuditStatus(fm.getAuditStatus());

      // 带 taskId → 只汇总该任务这一段活
      if (StringUtils.isNotEmpty(taskId))
      {
          return buildTaskReport(vo, taskId);
      }

      /*
       * 有 task_id 的过程按任务归位，没有的（数据组 / 过渡期老数据）按派发记录归位。
       */
      List<FileDevProcess> processes = fileDevProcessMapper.selectByFileId(fileId);
      // 开发人昵称缓存：同一人常出现在多道工序，避免逐条查库
      Map<Long, String> nickCache = new HashMap<>();
      Map<Long, List<FileDevProcess>> byTask = new HashMap<>();
      Map<String, List<FileDevProcess>> byAssign = new HashMap<>();
      if (processes != null)
      {
          for (FileDevProcess p : processes)
          {
              if (p.getTaskId() != null)
              {
                  byTask.computeIfAbsent(p.getTaskId(), k -> new ArrayList<>()).add(p);
              }
              else if (p.getAssignId() != null)
              {
                  byAssign.computeIfAbsent(p.getAssignId(), k -> new ArrayList<>()).add(p);
              }
          }
      }

      // 任务 → 线：一条 staff 派发记录可能对应多个任务（工业化线的开发 / 测试各一个）
      com.ruoyi.file.domain.SysDevTask taskQuery = new com.ruoyi.file.domain.SysDevTask();
      taskQuery.setSourceFileId(fileId);
      List<com.ruoyi.file.domain.SysDevTask> allTasks = sysDevTaskMapper.selectSysDevTaskList(taskQuery);
      Map<String, List<com.ruoyi.file.domain.SysDevTask>> tasksByAssign = new HashMap<>();
      if (allTasks != null)
      {
          for (com.ruoyi.file.domain.SysDevTask t : allTasks)
          {
              tasksByAssign.computeIfAbsent(t.getSourceAssignId(), k -> new ArrayList<>()).add(t);
          }
      }

      // 线：人员级（staff）与返工级（rework）都算
      FileAssign query = new FileAssign();
      query.setFileId(fileId);
      List<FileAssign> assigns = fileAssignMapper.selectFileAssignList(query);
      int attachCount = 0;
      int processCount = 0;
      for (FileAssign a : assigns)
      {
          if (!LEVEL_STAFF.equals(a.getAssignLevel()) && !LEVEL_REWORK.equals(a.getAssignLevel()))
          {
              continue;
          }
          ReqReportVo.Line line = new ReqReportVo.Line();
          line.setAssignId(a.getAssignId());
          line.setLineType(a.getLineType());
          line.setGroupCode(a.getGroupCode());
          line.setAssignLevel(a.getAssignLevel());
          line.setDevUserName(a.getDevUserName());
          line.setDevUserNickName(a.getDevUserNickName());
          line.setAssignTime(a.getAssignTime());
          line.setUpperVerifyTime(a.getUpperVerifyTime());
          line.setUpperVerifyName(a.getUpperVerifyName());
          line.setDone(isLineDone(a));

          // 先按任务取，取不到再回退按派发记录取
          List<FileDevProcess> ps = new ArrayList<>();
          List<com.ruoyi.file.domain.SysDevTask> myTasks = tasksByAssign.get(a.getAssignId());
          if (myTasks != null)
          {
              for (com.ruoyi.file.domain.SysDevTask t : myTasks)
              {
                  List<FileDevProcess> tp = byTask.get(t.getTaskId());
                  if (tp != null)
                  {
                      ps.addAll(tp);
                  }
              }
          }
          if (ps.isEmpty())
          {
              List<FileDevProcess> ap = byAssign.get(a.getAssignId());
              if (ap != null)
              {
                  ps = ap;
              }
          }
          if (!ps.isEmpty())
          {
              for (FileDevProcess p : ps)
              {
                  ReqReportVo.Process pv = new ReqReportVo.Process();
                  pv.setProcessId(p.getProcessId());
                  pv.setSeqNo(p.getSeqNo());
                  pv.setProcessName(p.getProcessName());
                  pv.setStatus(p.getStatus());
                  pv.setNeedAttach(p.getNeedAttach());
                  pv.setAttachName(p.getAttachName());
                  pv.setHasAttach(!StringUtils.isEmpty(p.getAttachPath()));
                  pv.setDevRemark(p.getDevRemark());
                  pv.setVerifyRemark(p.getVerifyRemark());
                  pv.setDevUserName(p.getDevUserName());
                  pv.setDevUserNickName(nickNameOf(p, nickCache));
                  pv.setDevFinishTime(p.getDevFinishTime());
                  if (!StringUtils.isEmpty(p.getAttachPath()))
                  {
                      attachCount++;
                  }
                  processCount++;
                  line.getProcesses().add(pv);
              }
              line.getProcesses().sort((x, y) -> Integer.compare(
                      x.getSeqNo() == null ? 0 : x.getSeqNo(),
                      y.getSeqNo() == null ? 0 : y.getSeqNo()));
          }
          vo.getLines().add(line);
      }
      vo.getLines().sort((x, y) -> {
          if (x.getAssignTime() == null) return 1;
          if (y.getAssignTime() == null) return -1;
          return x.getAssignTime().compareTo(y.getAssignTime());
      });
      vo.setProcessCount(processCount);
      vo.setAttachCount(attachCount);
      log.info("[AssignSvc] getReqReport 汇总：线={} 过程={} 附件={}",
              vo.getLines().size(), processCount, attachCount);
      return vo;
  }

  /**
   * 只汇总一个任务的过程与附件。
   * <p>
   * 返回结构沿用 {@link ReqReportVo}：只装一条「线」，即当前任务。
   */
  private ReqReportVo buildTaskReport(ReqReportVo vo, String taskId)
  {
      Long tid;
      try
      {
          tid = Long.valueOf(taskId);
      }
      catch (NumberFormatException e)
      {
          log.warn("[AssignSvc] getReqReport taskId 非法：{}", taskId);
          return vo;
      }
      com.ruoyi.file.domain.SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(tid);
      if (task == null)
      {
          log.warn("[AssignSvc] getReqReport 任务不存在：{}", taskId);
          return vo;
      }

      ReqReportVo.Line line = new ReqReportVo.Line();
      line.setAssignId(task.getSourceAssignId());
      line.setLineType(task.getLineType());
      line.setGroupCode(task.getGroupCode());
      line.setAssignLevel(LEVEL_STAFF);
      line.setDevUserName(task.getDevelopUserName());
      line.setDevUserNickName(task.getDevelopUserNickName());
      line.setAssignTime(task.getOrderTime());
      // 任务已结单（40）即这一段活做完了
      line.setDone(TASK_CLOSED.equals(task.getTaskStatus()));

      List<FileDevProcess> ps = fileDevProcessMapper.selectByTaskId(tid);
      Map<Long, String> nickCache = new HashMap<>();
      int attachCount = 0;
      if (ps != null)
      {
          for (FileDevProcess p : ps)
          {
              ReqReportVo.Process pv = new ReqReportVo.Process();
              pv.setProcessId(p.getProcessId());
              pv.setSeqNo(p.getSeqNo());
              pv.setProcessName(p.getProcessName());
              pv.setStatus(p.getStatus());
              pv.setNeedAttach(p.getNeedAttach());
              pv.setAttachName(p.getAttachName());
              pv.setHasAttach(!StringUtils.isEmpty(p.getAttachPath()));
              pv.setDevRemark(p.getDevRemark());
              pv.setVerifyRemark(p.getVerifyRemark());
              pv.setDevUserName(p.getDevUserName());
              pv.setDevUserNickName(nickNameOf(p, nickCache));
              pv.setDevFinishTime(p.getDevFinishTime());
              if (!StringUtils.isEmpty(p.getAttachPath()))
              {
                  attachCount++;
              }
              line.getProcesses().add(pv);
          }
          line.getProcesses().sort((x, y) -> Integer.compare(
                  x.getSeqNo() == null ? 0 : x.getSeqNo(),
                  y.getSeqNo() == null ? 0 : y.getSeqNo()));
      }
      vo.getLines().add(line);
      vo.setProcessCount(line.getProcesses().size());
      vo.setAttachCount(attachCount);
      log.info("[AssignSvc] getReqReport（按任务）taskId={} 过程={} 附件={}",
              taskId, line.getProcesses().size(), attachCount);
      return vo;
  }

  /**
   * 工序开发人昵称。
   * <p>
   * 按 {@code dev_user_id} 关联 sys_user：{@code dev_user_name} 存的是账号，
   * 用户改过账号或已删时按账号取不到人。结果进 cache，同一人多道工序只查一次。
   *
   * @param p     工序记录
   * @param cache devUserId → 昵称
   * @return 昵称；取不到返回 null
   */
  private String nickNameOf(FileDevProcess p, Map<Long, String> cache)
  {
      Long uid = p == null ? null : p.getDevUserId();
      if (uid == null)
      {
          return null;
      }
      if (cache.containsKey(uid))
      {
          return cache.get(uid);
      }
      String nick = null;
      try
      {
          SysUser user = sysUserMapper.selectUserById(uid);
          nick = user == null ? null : user.getNickName();
      }
      catch (Exception e)
      {
          log.warn("[AssignSvc] 取工序开发人昵称失败：devUserId={}", uid, e);
      }
      cache.put(uid, nick);
      return nick;
  }

  @Override
  public FileDevProcess getProcessById(String processId)
  {
      if (StringUtils.isEmpty(processId))
      {
          return null;
      }
      return fileDevProcessMapper.selectByProcessId(processId);
  }

  @Override
  public com.ruoyi.file.domain.FileDevProcessHist getArchivedProcessById(String processId)
  {
      if (StringUtils.isEmpty(processId))
      {
          return null;
      }
      return fileDevProcessHistMapper.selectByProcessId(processId);
  }

  @Override
  public java.util.List<com.ruoyi.file.domain.FileDevProcessHist> listProcessHistory(Long taskId)
  {
      if (taskId == null)
      {
          return new ArrayList<>();
      }
      List<com.ruoyi.file.domain.FileDevProcessHist> rows =
              fileDevProcessHistMapper.selectByTaskId(taskId);
      return rows == null ? new ArrayList<>() : rows;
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
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult tryFinish(String fileId, String remark)
    {
        /*
         * 无需求表任务的工序用 NOFILE:<taskId> 占位，不是真实需求表。
         * 直接返回 null（调用方按「无需收口」处理），否则会拿假 ID 去锁真实表。
         */
        if (StringUtils.isEmpty(fileId) || fileId.startsWith(NO_FILE_KEY_PREFIX))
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
        if (!isSuccess(flowResult))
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
        query.setAssignLevel(LEVEL_GROUP);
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
    private boolean isLineDone(FileAssign staffAssign)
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

    /* ================================================================
       权限校验
       ================================================================ */

    /**
     * 派发权限校验：当前用户须为管理员或该组的派发人员角色。
     *
     * @param group 派出方所属的组
     * @return 无权限时返回错误结果；有权限返回 null
     */
    private AjaxResult checkDispatcherPermission(DevGroupEnum group)
    {
        if (group == null)
        {
            log.warn("[AssignSvc] 权限校验：组为 null，直接拒绝");
            return AjaxResult.error("无法确定该需求所属的组");
        }
        boolean isAdmin = SecurityUtils.isAdmin();
        boolean hasRole = SecurityUtils.hasRole(group.getDispatcherRole());
        log.info("[AssignSvc] 权限校验：组={} 需要派发人员角色={} 当前用户isAdmin={} hasRole={}",
                group.getCode(), group.getDispatcherRole(), isAdmin, hasRole);
        if (isAdmin)
        {
            return null;
        }
        if (hasRole)
        {
            return null;
        }
        log.warn("[AssignSvc] 权限校验失败：不是「{}」的派发人员", group.getLabel());
        return AjaxResult.error("无权操作「" + group.getLabel() + "」的需求，仅限该组的派发人员操作");
    }

    /** 当前登录用户 + 角色的一行摘要（调试用） */
    private String curUserBrief()
    {
        try
        {
            SysUser u = SecurityUtils.getLoginUser().getUser();
            if (u == null)
            {
                return "<未登录>";
            }
            StringBuilder sb = new StringBuilder();
            sb.append("userId=").append(u.getUserId())
              .append(" username=").append(u.getUserName())
              .append(" nick=").append(u.getNickName())
              .append(" isAdmin=").append(SecurityUtils.isAdmin(u.getUserId()))
              .append(" roles=[");
            if (u.getRoles() != null)
            {
                for (SysRole role : u.getRoles())
                {
                    sb.append(role.getRoleKey()).append(" ");
                }
            }
            return sb.append("]").toString();
        }
        catch (Exception e)
        {
            return "<取用户信息失败: " + e.getMessage() + ">";
        }
    }

    /** 用户列表压成 name(id) 形式；SysUser 无可读的 toString */
    private List<String> briefUsers(List<SysUser> users)
    {
        List<String> brief = new ArrayList<>();
        if (users == null)
        {
            return brief;
        }
        int nulls = 0;
        for (SysUser u : users)
        {
            // MyBatis 可能向列表塞入 null 元素，此处跳过并计数
            if (u == null)
            {
                nulls++;
                continue;
            }
            brief.add(u.getNickName() + "(" + u.getUserName() + "/id=" + u.getUserId() + ")");
        }
        if (nulls > 0)
        {
            brief.add("<" + nulls + " 个 null 元素！去查该查询的列名是否与属性对不上>");
        }
        return brief;
    }

    /* ================================================================
       内部辅助
       ================================================================ */

    /**
     * 按组合派发到工业化组。
     * <p>
     * 成员表只做状态流转 40→50，不写组级派发记录 —— 派发主体是组合，
     * 有组合的表不在 sys_file_assign 里留工业化组记录，因此不会出现在工业化待派清单里。
     * 无组合的表仍走 {@link #assignToGroupInternal}，照旧写记录。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignComboToGroup(String comboId, String groupCode, String remark)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return AjaxResult.error("组合ID不能为空");
        }
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + groupCode);
        }
        if (group != DevGroupEnum.INDUSTRIAL)
        {
            return AjaxResult.error("组合派发只能派给工业化组");
        }

        com.ruoyi.file.domain.SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
        if (combo == null || "1".equals(combo.getDelFlag()))
        {
            return AjaxResult.error("组合不存在");
        }
        if (!"0".equals(combo.getStatus()))
        {
            return AjaxResult.error("该组合已派发，不能重复下发");
        }

        java.util.List<com.ruoyi.file.domain.SysReqComboItem> items =
                sysReqComboMapper.selectItemsByComboId(comboId);
        if (items == null || items.isEmpty())
        {
            return AjaxResult.error("组合没有成员表");
        }

        // 预检：逐表收集问题，一次性列出是哪几张表。
        // 有组合的表没有工业化组派发记录，不能再用判重校验，只能查状态。
        java.util.List<String> problems = new java.util.ArrayList<>();
        for (com.ruoyi.file.domain.SysReqComboItem it : items)
        {
            String fid = it.getFileId();
            String name = StringUtils.isEmpty(it.getFileName()) ? fid : it.getFileName();
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm == null)
            {
                problems.add("「" + name + "」需求表不存在");
                continue;
            }
            if ("1".equals(fm.getIsFolder()))
            {
                problems.add("「" + name + "」是文件夹，不可派发");
                continue;
            }
            String st = fm.getAuditStatus();
            if (ReqStatusEnum.FINISHED.getCode().equals(st))
            {
                problems.add("「" + name + "」已完成，如需重做请先走临时派单");
            }
            else if (!ReqStatusEnum.ARCHIVED.getCode().equals(st)
                    && !ReqStatusEnum.DEVELOPING.getCode().equals(st))
            {
                problems.add("「" + name + "」当前状态为「"
                        + ReqStatusEnum.labelOf(st) + "」，不可派发");
            }
        }
        if (!problems.isEmpty())
        {
            return AjaxResult.error("组合中有 " + problems.size() + " 张表无法派发："
                    + String.join("；", problems));
        }

        // 回写组合：主成员取槽位最小的那张，用于展示定位
        com.ruoyi.file.domain.SysReqComboItem main = items.get(0);
        for (com.ruoyi.file.domain.SysReqComboItem it : items)
        {
            if (it.getElemSeq() != null && main.getElemSeq() != null
                    && it.getElemSeq() < main.getElemSeq())
            {
                main = it;
            }
        }
        int rows = sysReqComboMapper.markComboAssigned(comboId, null, currentNickName(), group.getCode());
        if (rows <= 0)
        {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return AjaxResult.error("该组合已派发，不能重复下发");
        }

        log.info("[AssignSvc] 组合 {} 已派发到{}，成员 {} 张，主表 {}",
                comboId, group.getLabel(), items.size(), main.getFileId());
        AjaxResult ok = AjaxResult.success("已派发到" + group.getLabel() + "，共 " + items.size() + " 张需求表");
        ok.put("comboId", comboId);
        ok.put("fileCount", items.size());
        return ok;
    }

    /**
     * 取当前版本 ID（最新已归档版本）。
     * <p>
     * 取不到时返回 null；判重按 {@code version_id is null} 精确匹配。
     */
    private String currentVersionId(String fileId)
    {
        try
        {
            FileVersion version = fileVersionService.selectCurrentVersionByFileId(fileId);
            return version == null ? null : version.getVersionId();
        }
        catch (Exception e)
        {
            log.warn("取当前版本失败，按无版本处理：{}", fileId, e);
            return null;
        }
    }

    /**
     * 查某需求在某个组 + 某个版本上的最新组级派发记录。
     *
     * @return 找到返回记录；没有返回 null
     */
    private FileAssign findGroupAssign(String fileId, String versionId, String groupCode)
    {
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        query.setGroupCode(groupCode);
        query.setVersionId(versionId);
        return fileAssignMapper.selectLatestGroupAssign(query);
    }

    /**
     * 由支线反查所属的组（按 roleKey 匹配成员角色）。
     *
     * @return 对应的组；无匹配返回 null
     */
    private DevGroupEnum groupOfLine(DevLineEnum line)
    {
        // 用成员角色反查
        return line == null ? null : DevGroupEnum.ofMemberRole(line.getRoleKey());
    }

    /**
     * 当前登录用户的昵称；取不到时退化为登录名
     */
    private String currentNickName()
    {
        try
        {
            SysUser user = SecurityUtils.getLoginUser().getUser();
            return user == null || StringUtils.isEmpty(user.getNickName())
                    ? SecurityUtils.getUsername()
                    : user.getNickName();
        }
        catch (Exception e)
        {
            return SecurityUtils.getUsername();
        }
    }

    /** 流转服务返回的结果是否成功（code == 200） */
    private boolean isSuccess(AjaxResult result)
    {
        if (result == null)
        {
            return false;
        }
        Object code = result.get(AjaxResult.CODE_TAG);
        return code != null && "200".equals(String.valueOf(code));
    }
}
