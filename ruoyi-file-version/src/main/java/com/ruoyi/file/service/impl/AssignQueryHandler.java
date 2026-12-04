package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.vo.DevAssignVo;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.domain.vo.ReqReportVo;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 派发查询处理器：人员、工序、待办、派发记录与报告汇总查询。 */
@Slf4j
@Component
public class AssignQueryHandler
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    /** 工序验收完后推进所属任务状态 */
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 返工时旧工序的归档表 */
    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessHistMapper fileDevProcessHistMapper;

    @Autowired
    private AssignSupport support;

    @Autowired
    private AssignProcessHandler processHandler;

    /**
     * 数据组线的「待收取 / 已收取」列表。
     * <p>
     * {@code line_type='data'} 的工序中 {@code status='2'} 视为已收取，其余为待收取。
     *
     * @param done 非 "0" 时取已收取
     */
    public List<Map<String, Object>> listDataGroupLines(String done)
    {
        return fileAssignMapper.selectDataGroupLines(done == null ? "0" : done);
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

    public List<SysUser> listDevUsers(String groupCode)
    {
        log.info("[AssignSvc] listDevUsers 入参 groupCode={} 用户={}", groupCode, support.curUserBrief());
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
                memberRole, users == null ? 0 : users.size(), support.briefUsers(users));
        // 过滤 null 元素，避免前端读取时报错
        if (users != null)
        {
            users.removeIf(u -> u == null);
        }
        return users;
    }

    public List<FileDevProcess> listProcesses(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return new ArrayList<>();
        }
        return fileDevProcessMapper.selectByFileId(fileId);
    }

    public List<MyTaskVo> listMyTasks(String status)
    {
        Long userId = SecurityUtils.getUserId();
        log.info("[AssignSvc] listMyTasks status={} userId={} 用户={}", status, userId, support.curUserBrief());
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
        log.info("[AssignSvc] listMyDispatcherTasks 开始，当前用户：{}", support.curUserBrief());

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

    /** 某任务下的全部工序（复用 fileDevProcessMapper.selectByTaskId） */
    public java.util.List<FileDevProcess> listProcessesByTask(Long taskId)
    {
        if (taskId == null)
        {
            return new java.util.ArrayList<>();
        }
        java.util.List<FileDevProcess> rows = fileDevProcessMapper.selectByTaskId(taskId);
        return rows == null ? new java.util.ArrayList<>() : rows;
    }

     /* ================================================================
         报告汇总视图
        ================================================================ */

    /**
     * 汇总一个需求下所有线的过程与附件；传入 taskId 时只汇总该任务。
     */
    public ReqReportVo getReqReport(String fileId, String taskId)
    {
        log.info("[AssignSvc] getReqReport fileId={} 用户={}", fileId, support.curUserBrief());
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
            if (!AssignSupport.LEVEL_STAFF.equals(a.getAssignLevel()) && !AssignSupport.LEVEL_REWORK.equals(a.getAssignLevel()))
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
            line.setDone(processHandler.isLineDone(a));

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
                    pv.setPackageName(p.getPackageName());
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
        line.setTaskId(task.getTaskId());
        line.setAssignId(task.getSourceAssignId());
        line.setLineType(task.getLineType());
        line.setGroupCode(task.getGroupCode());
        line.setAssignLevel(AssignSupport.LEVEL_STAFF);
        line.setDevUserName(task.getDevelopUserName());
        line.setDevUserNickName(task.getDevelopUserNickName());
        line.setAssignTime(task.getOrderTime());
        // 任务已结单（40）即这一段活做完了
        line.setDone(AssignSupport.TASK_CLOSED.equals(task.getTaskStatus()));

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
                pv.setPackageName(p.getPackageName());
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

    public FileDevProcess getProcessById(String processId)
    {
        if (StringUtils.isEmpty(processId))
        {
            return null;
        }
        return fileDevProcessMapper.selectByProcessId(processId);
    }

    public com.ruoyi.file.domain.FileDevProcessHist getArchivedProcessById(String processId)
    {
        if (StringUtils.isEmpty(processId))
        {
            return null;
        }
        return fileDevProcessHistMapper.selectByProcessId(processId);
    }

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
}
