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
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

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

    /** 任务已结单（sys_dev_task.task_status） */
    private static final String TASK_CLOSED = "40";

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

        return AjaxResult.success("已派发到「" + String.join("」「", assignedLabels) + "」");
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

        // 结单后把任务覆盖的每一张需求表都收口（多表项目必须逐张处理）
        finishAllFilesOfTask(taskId, task.getSourceFileId());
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
            tryFinish(fid, "开发任务已结单，自动标记需求已完成");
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

        return AjaxResult.success("已返工：从「" + fromProcess.getProcessName() + "」重走，派给「"
                + devUser.getNickName() + "」（" + (newProcesses.size() - fromIndex) + " 个过程重做）");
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
            Integer s = p.getSeqNo() == null ? Integer.valueOf(0) : p.getSeqNo();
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
            fromCode = seqByCode.keySet().iterator().next();
        }
        Integer fromSeq = seqByCode.get(fromCode);
        if (fromSeq == null)
        {
            return AjaxResult.error("返工点不在该任务的工序清单里，请刷新后重试");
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

        // 从返工点起，该任务下每张表的工序一起归零并改派
        int resetRows = fileDevProcessMapper.resetProcessesFromSeq(taskId, fromSeq,
                devUser.getUserId(), devUser.getUserName());
        if (resetRows == 0)
        {
            markRollbackOnly();
            return AjaxResult.error("没有需要重做的工序，请刷新后重试");
        }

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
                + task.getTaskNo() + " 从「" + fromCode + "」重走，派给 " + devUser.getNickName()
                + "（" + resetRows + " 道工序重做，涉及 " + fileIds.size() + " 张表；原记录保留）"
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

        return AjaxResult.success("已返工：任务 " + task.getTaskNo() + " 从「" + fromCode + "」重走，派给「"
                + devUser.getNickName() + "」（" + resetRows + " 道工序重做，" + reverted + " 张表退回开发中）");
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
            if (!PROCESS_FINISHED.equals(p.getStatus()))
            {
                return AjaxResult.error("只能从已完成的工序返工；「"
                        + (StringUtils.isEmpty(p.getProcessName()) ? processCode : p.getProcessName())
                        + "」当前不在已完成状态");
            }
            int s = p.getSeqNo() == null ? 0 : p.getSeqNo();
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

        // 从返工点起归零并改派；之前已完成的工序保持原样
        int resetRows = fileDevProcessMapper.resetProcessesFromSeq(taskId, fromSeq,
                devUser.getUserId(), devUser.getUserName());
        if (resetRows == 0)
        {
            markRollbackOnly();
            return AjaxResult.error("没有需要重做的工序，请刷新后重试");
        }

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
                + devUser.getNickName() + "（" + resetRows + " 道工序"
                + (wasClosed ? "，任务重开" : "，任务保持进行中") + "）"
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

        return AjaxResult.success("已返工：从「" + fromName + "」重走，派给「"
                + devUser.getNickName() + "」（" + resetRows + " 道工序重做"
                + (wasClosed ? "，" + reverted + " 张表退回开发中" : "") + "）");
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
                return AjaxResult.error("需求「" + name + "」已在「" + group.getLabel()
                        + "」建过任务，不能关闭派发；如需终止请先结单");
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
                        return AjaxResult.error("该派发下已有人接手，不能关闭；如需终止请走任务结单或作废工序");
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
        return AjaxResult.success("已关闭「" + group.getLabel() + "」的派发（" + closed + " 条）"
                + (reverted > 0 ? "，" + reverted + " 张需求表退回已归档" : ""));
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

  @Override
  public FileDevProcess getProcessById(String processId)
  {
      if (StringUtils.isEmpty(processId))
      {
          return null;
      }
      return fileDevProcessMapper.selectByProcessId(processId);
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
        // 锁需求行，使并发收口请求串行化
        fileManageMapper.lockRowByFileId(fileId);

        if (!canFinish(fileId))
        {
            return null;
        }
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.FINISH, remark);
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
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        query.setAssignLevel(LEVEL_GROUP);
        List<FileAssign> groups = fileAssignMapper.selectFileAssignList(query);
        if (groups == null || groups.isEmpty())
        {
            return false;
        }
        for (FileAssign groupAssign : groups)
        {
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
         * 全部任务，全部已结单（40）才算完成；没有任务算未完成。
         */
        String groupCode = groupAssign.getGroupCode();
        int total = sysDevTaskMapper.countTaskByFileAndGroup(fileId, groupCode);
        if (total <= 0)
        {
            return false;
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
