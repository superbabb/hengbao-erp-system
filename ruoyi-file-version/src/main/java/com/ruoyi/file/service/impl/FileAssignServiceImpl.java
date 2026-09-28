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
import com.ruoyi.file.domain.vo.LineVerifyVo;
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
     * S10（2026-09-23）：数据组线的「待收取 / 已收取」。
     * <p>
     * 口径：{@code line_type='data'} 的工序，{@code status='2'} 视为已收取，
     * 其余为待收取（已用根目录 report.rpt 验证：现状 2 条需求、工序均为 '0'）。
     * 数据组不建台账，这两张列表完全由工序状态推导，不新增表。
     */
    @Override
    public java.util.List<java.util.Map<String, Object>> listDataGroupLines(String done)
    {
        return fileAssignMapper.selectDataGroupLines(done == null ? "0" : done);
    }

    /*
     * 线路编码（system / data / industrial）统一由 DevLineEnum 维护，
     * 组编码与层级统一由 DevGroupEnum 维护，不在这里再放一份常量 ——
     * 这种“双份定义”最容易不一致（isValidLine / lineLabel 曾因此把数据组错叫成系统线）。
     */

    /** 派发层级：组级（第 1、2 层都是派到「组」，用 group_code 区分是哪一层） */
    private static final String LEVEL_GROUP = "group";

    /** 派发层级：人员级（第 3 层） */
    private static final String LEVEL_STAFF = "staff";

    /** 派发层级：返工级（T25 临时派单开出来的线） */
    private static final String LEVEL_REWORK = "rework";

    /** 过程状态：未开始（驳回退回后也回到这里） */
    private static final String PROCESS_NOT_STARTED = "0";

    /** 过程状态：待验收（开发人员已提交，等派发人员确认） */
    private static final String PROCESS_PENDING_VERIFY = "1";

    /** 过程状态：已完成（派发人员验收通过） */
    private static final String PROCESS_FINISHED = "2";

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

    /** S3.5 第 2 项：工序验收完之后要把所属任务推到「待结单」 */
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /* ================================================================
       第 1 层：审核派发到组
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark)
    {
        return assignToGroupInternal(fileId, groupCodes, remark, true);
    }

    /* ================================================================
       第 2 层：开发组派发组长分派到下辖组
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToSubGroups(String fileId, List<String> groupCodes, String remark)
    {
        return assignToGroupInternal(fileId, groupCodes, remark, false);
    }

    /**
     * 「派发到组」的共用实现 —— 第 1 层与第 2 层只差三件事：
     * <ol>
     *   <li>可选去向不同：第 1 层是顶层组，第 2 层是开发组的下辖组；</li>
     *   <li>第 2 层要求「已派到开发组」作为前提；</li>
     *   <li>第 1 层可能触发 40 → 50 的流转，第 2 层要求已经是 50。</li>
     * </ol>
     *
     * @param topLevel true = 第 1 层（审核），false = 第 2 层（开发组派发组长）
     */
    private AjaxResult assignToGroupInternal(String fileId, List<String> groupCodes,
                                             String remark, boolean topLevel)
    {
        log.info("[AssignSvc] assignToGroupInternal 入口 topLevel={} fileId={} groupCodes={} remark={} 用户={}",
                topLevel, fileId, groupCodes, remark, curUserBrief());
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        if (groupCodes == null || groupCodes.isEmpty())
        {
            return AjaxResult.error(topLevel
                    ? "请至少选择一个派发去向（数据组 / 开发组）"
                    : "请至少选择一个组（系统组 / 工业化组）");
        }

        // 1. 去重（前端多选框理论上不会重复，但接口不应依赖调用方守规矩）
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(groupCodes));

        // 2. 逐条校验：组合法 + 层级正确。
        //    任一条不合法就整个请求失败，不做“部分成功”——
        //    一次提交的几个组是一个整体意图，半途而废比直接报错更难收拾。
        List<DevGroupEnum> groups = new ArrayList<>();
        for (String groupCode : distinct)
        {
            DevGroupEnum group = DevGroupEnum.of(groupCode);
            if (group == null)
            {
                return AjaxResult.error("无效的开发组：" + groupCode);
            }
            if (topLevel != group.isTop())
            {
                return AjaxResult.error(topLevel
                        ? "「" + group.getLabel() + "」不是顶层派发去向，审核只能派到数据组 / 开发组"
                        : "「" + group.getLabel() + "」不是开发组的下辖组，该层只能派到系统组 / 工业化组");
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

        // 4. 第 2 层的前提与权限：必须已派到开发组，且操作者是开发组的派发人员
        FileAssign parentAssign = null;
        if (!topLevel)
        {
            AjaxResult permCheck = checkDispatcherPermission(DevGroupEnum.DEVELOP);
            if (permCheck != null)
            {
                return permCheck;
            }
            parentAssign = findGroupAssign(fileId, versionId, DevGroupEnum.DEVELOP.getCode());
            log.info("[AssignSvc] 第2层：开发组父派发记录={} versionId={}",
                    parentAssign == null ? "无" : parentAssign.getAssignId(), versionId);
            if (parentAssign == null)
            {
                return AjaxResult.error("该需求尚未派发到「开发组」，请先由审核派发到开发组");
            }
        }

        // 5. 同一组不可重复派发（返工走临时派单，不占用本条判定）。
        //    判重带版本：需求按版本跟踪，同需求 V2 派发时不能拿 V1 的记录挡。
        for (DevGroupEnum group : groups)
        {
            if (findGroupAssign(fileId, versionId, group.getCode()) != null)
            {
                return AjaxResult.error("该需求已派发到「" + group.getLabel() + "」，请勿重复派发");
            }
        }

        // 6. 状态处理
        String currentStatus = fileReqFlowService.getStatus(fileId);
        if (topLevel)
        {
            // 40 已归档 → 50 开发中；已是 50（还有别的线在跑）则不再流转。
            // 60 已完成说明所有线都结束了，此时要新开线路应先走「临时派单」（T25），
            // 否则主线得从 60 退回 50，那是一个独立的动作，不该藏在派发里。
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
        }
        else
        {
            // 第 2 层不再触发流转，只要求主线已在开发中
            if (!ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
            {
                return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                        + "」，仅「开发中」可分派到系统组 / 工业化组");
            }
        }

        // 7. 逐条写入组级派发记录
        List<String> assignedLabels = new ArrayList<>();
        for (DevGroupEnum group : groups)
        {
            FileAssign assign = new FileAssign();
            assign.setAssignId(String.valueOf(IdUtil.getSnowflake().nextId()));
            assign.setFileId(fileId);
            // 派到组时**不写 line_type**：工业化组一条组级记录对应两条支线，
            // 支线要等第 3 层派人时才定。
            assign.setLineType(null);
            assign.setGroupCode(group.getCode());
            assign.setVersionId(versionId);
            assign.setAssignLevel(LEVEL_GROUP);
            assign.setParentAssignId(parentAssign == null ? null : parentAssign.getAssignId());
            assign.setAssignBy(SecurityUtils.getUsername());
            assign.setAssignByName(currentNickName());
            assign.setAssignTime(DateUtils.getNowDate());
            assign.setAssignRemark(remark);
            assign.setCreateBy(SecurityUtils.getUsername());
            fileAssignMapper.insertFileAssign(assign);

            // 自助式的组（数据组）：派到组即开工 ——
            // 没有「派人」这一步，但要把这条「线」与它的过程先建出来，
            // 否则组内成员看不到待办、整单完成也判不出来。
            if (!group.requiresStaff())
            {
                autoOpenLine(fileId, versionId, group, assign, remark);
            }

            assignedLabels.add(group.getLabel());
        }

        return AjaxResult.success("已派发到「" + String.join("」「", assignedLabels) + "」");
    }

    /**
     * 为**自助式**的组（数据组）自动开线。
     * <p>
     * 审核派到数据组后，不需要谁来「派人」：这条线当场就建出来，
     * 只是**不指定人**（{@code dev_user_id} 为空）——
     * 组内任何成员都能在「我的任务」里看到它并完成，完成即结束，不经验收。
     * <p>
     * 用户 2026-09-20 的原话：
     * 「数据组所有成员都能看到需求；随便一个数据组成员点击完成，
     *   不需要验收，这条线直接算作结束。」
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
                // dev_user_id 留空：这条线没有指定人，组内任何成员都能完成
                process.setDevUserId(null);
                process.setDevUserName(null);
                process.setCreateBy(SecurityUtils.getUsername());
                processes.add(process);
            }
            fileDevProcessMapper.batchInsertFileDevProcess(processes);
        }
    }

    /**
     * 这条线是否是**自助式**（不需要派人 / 验收）。
     * <p>
     * 判据是它所属的组：{@code requiresStaff()} 为 false 的组（目前只有数据组）。
     */
    private boolean isSelfServiceLine(FileDevProcess process)
    {
        DevGroupEnum group = groupOfLine(DevLineEnum.of(process.getLineType()));
        return group != null && !group.requiresStaff();
    }

    /**
     * 未指定人的过程能不能由当前用户认领 —— 必须是他所在组的过程。
     */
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

    /**
     * 当前用户所在的组（成员角色对应的），用于认领自助式组的过程。
     */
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
       第 3 层：组派发人员派人到具体开发者
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToStaff(String fileId, List<String> lineTypes, List<Long> devUserIds, String remark)
    {
        log.info("[AssignSvc] ===== assignToStaff 第3层派人 开始 =====");
        log.info("[AssignSvc] 入参 fileId={} lineTypes={} devUserIds={} remark={}", fileId, lineTypes, devUserIds, remark);
        log.info("[AssignSvc] 当前用户：{}", curUserBrief());
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        if (lineTypes == null || lineTypes.isEmpty())
        {
            return AjaxResult.error("请至少选择一条开发支线");
        }
        if (devUserIds == null || devUserIds.size() != lineTypes.size())
        {
            return AjaxResult.error("开发支线与开发人员必须一一对应");
        }

        // 1. 需求存在且处于开发中
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        String currentStatus = fileReqFlowService.getStatus(fileId);
        if (!ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，仅「开发中」可派人");
        }

        String versionId = currentVersionId(fileId);

        // 2. 逐条校验：支线合法、所属组已派发、本组权限、该支线未派过
        List<DevLineEnum> lines = new ArrayList<>();
        List<DevGroupEnum> lineGroups = new ArrayList<>();
        for (int i = 0; i < lineTypes.size(); i++)
        {
            String lineType = lineTypes.get(i);
            Long devUserId = devUserIds.get(i);

            DevLineEnum line = DevLineEnum.of(lineType);
            if (line == null)
            {
                return AjaxResult.error("无效的开发支线：" + lineType);
            }
            if (devUserId == null)
            {
                return AjaxResult.error("请为「" + line.getLabel() + "」选择开发人员");
            }

            DevGroupEnum group = groupOfLine(line);
            if (group == null)
            {
                return AjaxResult.error("支线「" + line.getLabel() + "」没有对应的组");
            }

            // 该支线所属的组必须已经派发过（第 1 层或第 2 层都可能）
            FileAssign groupAssign = findGroupAssign(fileId, versionId, group.getCode());
            log.info("[AssignSvc]   支线 {} → 组 {}，组级派发记录={}（versionId={}）",
                    lineType, group.getCode(),
                    groupAssign == null ? "无（未派发到该组）" : groupAssign.getAssignId(), versionId);
            if (groupAssign == null)
            {
                return AjaxResult.error("该需求尚未派发到「" + group.getLabel()
                        + "」，请先派发到组");
            }

            // 权限：只能派本组的支线（管理员不受限）
            AjaxResult permCheck = checkDispatcherPermission(group);
            log.info("[AssignSvc]   支线 {} 权限校验结果：{}", lineType, permCheck);
            if (permCheck != null)
            {
                return permCheck;
            }

            // 同一支线不重复派人（重新派发属于 T13 的职责）
            FileAssign staffQuery = new FileAssign();
            staffQuery.setFileId(fileId);
            staffQuery.setLineType(lineType);
            staffQuery.setAssignLevel(LEVEL_STAFF);
            List<FileAssign> staffList = fileAssignMapper.selectFileAssignList(staffQuery);
            if (staffList != null && !staffList.isEmpty())
            {
                return AjaxResult.error("「" + line.getLabel() + "」已派人，如需更换请使用重新派发");
            }

            lines.add(line);
            lineGroups.add(group);
        }

        // 3. 逐条写入（同一个事务，前面全部校验通过后才落库）
        List<String> messages = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++)
        {
            DevLineEnum line = lines.get(i);
            DevGroupEnum group = lineGroups.get(i);
            Long devUserId = devUserIds.get(i);
            String lineType = line.getCode();

            // 3.1 开发人员必须存在且启用
            SysUser devUser = sysUserMapper.selectUserById(devUserId);
            log.info("[AssignSvc]   待派开发人员 devUserId={} → {}", devUserId,
                    devUser == null ? "查不到" : (devUser.getNickName() + "/" + devUser.getUserName()
                            + " 状态=" + devUser.getStatus()));
            if (devUser == null)
            {
                return AjaxResult.error("开发人员不存在");
            }
            if (!"0".equals(devUser.getStatus()))
            {
                return AjaxResult.error("开发人员「" + devUser.getNickName() + "」已停用，无法派发");
            }

            FileAssign groupAssign = findGroupAssign(fileId, versionId, group.getCode());

            // 3.2 写人员级派发记录
            String assignId = String.valueOf(IdUtil.getSnowflake().nextId());
            FileAssign staffAssign = new FileAssign();
            staffAssign.setAssignId(assignId);
            staffAssign.setFileId(fileId);
            staffAssign.setDevUserId(devUser.getUserId());
            staffAssign.setDevUserName(devUser.getUserName());
            staffAssign.setDevUserNickName(devUser.getNickName());
            staffAssign.setLineType(lineType);
            staffAssign.setGroupCode(group.getCode());
            staffAssign.setVersionId(versionId);
            staffAssign.setAssignLevel(LEVEL_STAFF);
            staffAssign.setParentAssignId(groupAssign == null ? null : groupAssign.getAssignId());
            staffAssign.setAssignBy(SecurityUtils.getUsername());
            staffAssign.setAssignByName(currentNickName());
            staffAssign.setAssignTime(DateUtils.getNowDate());
            staffAssign.setAssignRemark(remark);
            staffAssign.setCreateBy(SecurityUtils.getUsername());
            fileAssignMapper.insertFileAssign(staffAssign);

            // 3.3 按线路模板生成全部过程记录（串行，起点均为「未开始」）
            List<FileDevProcess> processes = new ArrayList<>();
            int seq = 1;
            for (DevLineEnum.ProcessDef def : line.getProcesses())
            {
                FileDevProcess process = new FileDevProcess();
                process.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
                process.setFileId(fileId);
                process.setAssignId(assignId);
                process.setLineType(lineType);
                process.setProcessCode(def.getCode());
                process.setProcessName(def.getName());
                process.setSeqNo(seq++);
                process.setNeedAttach(def.isNeedAttach() ? "1" : "0");
                process.setStatus(PROCESS_NOT_STARTED);
                process.setDevUserId(devUser.getUserId());
                process.setDevUserName(devUser.getUserName());
                process.setCreateBy(SecurityUtils.getUsername());
                processes.add(process);
            }
            fileDevProcessMapper.batchInsertFileDevProcess(processes);

            messages.add(line.getLabel() + " → " + devUser.getNickName()
                    + "（" + processes.size() + " 个过程）");
        }

        return AjaxResult.success("已派人：" + String.join("；", messages));
    }

    /* ================================================================
       查询
       ================================================================ */

    @Override
    public List<DevAssignVo> listPendingSubAssigns(String groupCode)
    {
        log.info("[AssignSvc] listPendingSubAssigns 入参 groupCode={} 用户={}", groupCode, curUserBrief());
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        // 只有「有下辖组」的组才有待分派清单 —— 数据组直接派人，没有这一层
        if (group == null || group.subGroups().isEmpty())
        {
            log.warn("[AssignSvc] listPendingSubAssigns 「{}」无下辖组或无此组，返回空", groupCode);
            return new ArrayList<>();
        }
        // 权限：该组的**派发人员**（方案 A：独立角色，不是成员角色）
        boolean isAdmin = SecurityUtils.isAdmin();
        boolean hasRole = SecurityUtils.hasRole(group.getDispatcherRole());
        log.info("[AssignSvc] listPendingSubAssigns 权限：isAdmin={} hasRole({})={}",
                isAdmin, group.getDispatcherRole(), hasRole);
        if (!isAdmin && !hasRole)
        {
            log.warn("[AssignSvc] listPendingSubAssigns 无「{}」派发人员权限，返回空", group.getLabel());
            return new ArrayList<>();
        }
        List<DevAssignVo> rows = fileAssignMapper.selectGroupPendingList(groupCode);
        log.info("[AssignSvc] listPendingSubAssigns 查到 {} 条待分派", rows == null ? 0 : rows.size());
        return rows;
    }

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
        // 组权限：只要本组的**派发人员**能取人。
        // 注意两个角色是两回事：查权限用 dispatcherRole（谁能派人），
        // 取人用 memberRole（可以被派的人）—— 后者是全体开发人员。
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
        // 兜底：把 null 元素挡在这里，别让它走到前端 ——
        // 前端 v-for 读 u.userId 会抛异常，整个组件渲染都会被打断。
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
        // 除「派给本人的」之外，还要带上「未指定人、属于我所在组」的过程 ——
        // 自助式的数据组线就是这个形态：组内谁都能看到、谁都能认领完成。
        List<MyTaskVo> rows = fileDevProcessMapper.selectMyTasks(userId, status, myMemberGroupCodes());
        log.info("[AssignSvc] listMyTasks 查到 {} 条（status={}）", rows == null ? 0 : rows.size(), status);
        return rows;
    }

    /**
     * 「我的任务」页的**派发人员待办**（T27 / 2026-09-20）。
     * <p>
     * 按当前用户实际持有的派发人员角色汇总四类东西：
     *
     * <pre>
     *   叶子组派发人员（system_leader / industrial_leader / data_leader）
     *     pendingAssign     —— 待派人（本组已派到、还没派人）
     *     processes         —— 待验收的过程
     *   开发组派发组长（dev_leader）
     *     pendingSubAssign  —— 待分派（审核已派到开发组、未分到子组）
     *     lines             —— 待验收的整条线
     * </pre>
     *
     * <p>不是派发人员的用户四者皆空，页面相应 Tab 不渲染。
     */
    @Override
    public Map<String, Object> listMyDispatcherTasks()
    {
        List<MyTaskVo> processes = new ArrayList<>();
        List<LineVerifyVo> lines = new ArrayList<>();
        List<DevAssignVo> pendingAssign = new ArrayList<>();
        List<DevAssignVo> pendingSubAssign = new ArrayList<>();
        // T13：已派人、还能换人的线（「待派人」页签的第二个列表）
        List<DevAssignVo> reassignable = new ArrayList<>();
        // T25：已经跑完、可以返工的线（临时派单）
        List<DevAssignVo> reworkable = new ArrayList<>();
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
                // 自助式的组（数据组）**不需要派人** —— 审核派到组即开工，
                // 所以它不会出现在「待派人」里（2026-09-20）
                if (group.requiresStaff())
                {
                    List<DevAssignVo> rows = fileAssignMapper.selectPendingStaffGroups(group.getCode());
                    log.info("[AssignSvc]     {} requiresStaff=true → 待派人 {} 条：{}",
                            group.getCode(), rows == null ? 0 : rows.size(), rows);
                    pendingAssign.addAll(rows);

                    // T13：已派人但还能换人的工序。
                    // 2026-09-23 修：数据源从 sys_file_assign 改为工序表（见 XML 注释），
                    // 粒度下沉到工序 —— 与 reassignProcess 的入参对齐。
                    // 组编码不在工序表里，查完由这里补上。
                    List<DevAssignVo> reassignRows =
                            fileAssignMapper.selectReassignableStaffLines(
                                    DevGroupEnum.lineCodesOf(group.getCode()));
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

                   // T25：已经跑完、可以返工的线
                    List<DevAssignVo> reworkRows = fileAssignMapper.selectReworkableLines(group.getCode());
                    log.info("[AssignSvc]     {} 可返工（临时派单）的线 {} 条：{}",
                            group.getCode(), reworkRows == null ? 0 : reworkRows.size(), reworkRows);
                    reworkable.addAll(reworkRows);
                }
                else
                {
                    log.info("[AssignSvc]     {} requiresStaff=false（自助式），不进待派人", group.getCode());
                }
                // S3.5（2026-09-22）：改成按**支线**查。新体系的工序挂在任务下、没有 assign_id，
        // 原来那句 join sys_file_assign 会把新数据整个滤掉，「待我验收」永远空。
        List<MyTaskVo> vRows = fileDevProcessMapper.selectPendingVerifyProcesses(
                DevGroupEnum.lineCodesOf(group.getCode()));
                    log.info("[AssignSvc]     {} 待验收过程 {} 条：{}",
                        group.getCode(), vRows == null ? 0 : vRows.size(), vRows);
                processes.addAll(vRows);
            }
            else
            {
                // 中间组（开发组）：待分派 + 待上级验收的线
                List<DevAssignVo> rows = fileAssignMapper.selectGroupPendingList(group.getCode());
                    log.info("[AssignSvc]     {} 是中间组 → 待分派 {} 条：{}",
                        group.getCode(), rows == null ? 0 : rows.size(), rows);
                pendingSubAssign.addAll(rows);
                List<LineVerifyVo> lRows = fileAssignMapper.selectPendingUpperVerifyLines();
                    log.info("[AssignSvc]     {} 待上级验收的线 {} 条：{}",
                        group.getCode(), lRows == null ? 0 : lRows.size(), lRows);
                lines.addAll(lRows);

                // T25：开发组派发组长也能发起返工 —— 它管的是下辖两个子组的线
                for (DevGroupEnum sub : group.subGroups())
                {
                    List<DevAssignVo> reworkRows = fileAssignMapper.selectReworkableLines(sub.getCode());
                    log.info("[AssignSvc]     {}（下辖）可返工（临时派单）的线 {} 条：{}",
                            sub.getCode(), reworkRows == null ? 0 : reworkRows.size(), reworkRows);
                    reworkable.addAll(reworkRows);
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("pendingAssign", pendingAssign);
        result.put("pendingSubAssign", pendingSubAssign);
        result.put("processes", processes);
        result.put("lines", lines);
        // 当前用户实际管辖的叶子组（派发人员身份）—— 前端用它把「开发组」固定下来
        result.put("reassignable", reassignable);
        result.put("reworkable", reworkable);
        result.put("myGroups", myLeafGroups(isAdmin));
        log.info("[AssignSvc] listMyDispatcherTasks 汇总：待派人={} 待分派={} 待验收过程={} 待验收线={}",
                pendingAssign.size(), pendingSubAssign.size(), processes.size(), lines.size());
        return result;
    }

    /**
     * 当前用户**实际管辖的叶子组**（派发人员身份）。
     * <p>
     * 前端用它把派人弹窗里的「开发组」固定下来 —— 派发人员本就只能派
     * 自己那一组，给一个能选到别组的单选框只会诱发误操作
     * （用户 2026-09-20 反馈：工业化组派发人员看到了三个组的选项）。
     * 一个人真的同时管两个组时，前端才需要让他选。
     *
     * @param isAdmin 管理员在此列出全部可派人的组（便于调试）
     * @return [{groupCode, groupLabel}, ...]
     */
    private List<Map<String, String>> myLeafGroups(boolean isAdmin)
    {
        List<Map<String, String>> groups = new ArrayList<>();
        for (DevGroupEnum group : DevGroupEnum.values())
        {
            // 只要「需要派人」的叶子组（开发组是中间层、数据组是自助式，都不算）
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
       开发人员：提交过程完成（T15）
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
        // 归属校验：可以是派给本人的过程，也可以是**未指定人**的过程
        // （自助式的数据组线：审核派到组即开工，组内任何成员都能认领完成）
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
        // 过程要求附件：本次没传、之前也没存过，就不让提交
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
        int rows = selfService
                ? fileDevProcessMapper.markProcessFinishedDirectly(processId,
                        SecurityUtils.getUserId(), currentNickName(), attachPath, attachName, remark)
                : fileDevProcessMapper.markProcessFinished(processId, attachPath, attachName, remark);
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
       派发人员：验收过程（T27，2026-09-20 本次实现）
       ================================================================ */

    /**
     * 某任务下的全部工序（2026-09-28）。
     * <p>
     * 直接复用 fileDevProcessMapper.selectByTaskId —— 与「我的任务」展开工序
     * 用的是同一个查询，不另立一套口径。
     */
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

    /**
     * 组长退回工序（2026-09-28）。
     * <p>
     * 退回后工序回到「未开始」，开发人员会重新在自己的「待完成」里看到它。
     * 不动任务级状态（task_status 保持 30）—— 于是任务仍留在组长的待验收列表里，
     * 他可以接着退回别的工序；全部工序都退回后它才自然消失。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult rejectProcessByLeader(String processId, String remark)
    {
        log.info("[AssignSvc] rejectProcessByLeader 入参 processId={} remark={} 用户={}",
                processId, remark, curUserBrief());
        if (StringUtils.isEmpty(processId))
        {
            return AjaxResult.error("过程ID不能为空");
        }

        // 权限：开发组派发组长（或管理员）—— 与 listPendingUpperVerify 同一套判法
        boolean admin = SecurityUtils.isAdmin();
        boolean leader = SecurityUtils.hasRole(DevGroupEnum.DEVELOP.getDispatcherRole());
        if (!admin && !leader)
        {
            return AjaxResult.error("只有开发组派发组长可以退回工序");
        }

        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("过程不存在");
        }
        /*
         * 前置：工序必须是「已完成(2)」。
         *
         * 2026-09-28 修正：第一版写的是 PROCESS_PENDING_VERIFY（待验收 "1"），
         * 那是**一级验收**的入口状态（组派发人员退给开发人员），
         * 组长这里是**二级验收** —— 他退的是**自己验收通过的活**，也就是 "2"。
         * 写错会导致：前端按钮不出现、就算出现也被这里拒掉，功能等于没有。
         */
        if (!PROCESS_FINISHED.equals(process.getStatus()))
        {
            return AjaxResult.error("该工序尚未完成，无需组长退回");
        }

        int rows = fileDevProcessMapper.markProcessRejectedByLeader(processId, remark);
        if (rows == 0)
        {
            return AjaxResult.error("退回失败，该工序状态已变化，请刷新后重试");
        }

        /*
         * 写业务日志（2026-09-28 用户拍板：退回要记、下载不记）。
         * 退回会改变别人的待办，必须留痕 —— 否则时间线上只有派发和返工，
         * 验收/退回这一段是空白的。
         */
        try
        {
            FileManage fileManage = fileManageMapper.selectFileManageById(process.getFileId());
            if (fileManage != null)
            {
                fileOperLogService.insertFileOperLog(fileManage, "verify_reject",
                        null, null,
                        StringUtils.isNotEmpty(remark) ? remark
                                : "组长退回工序：" + process.getProcessName(),
                        null, null);
            }
        }
        catch (Exception e)
        {
            // 日志失败不该影响退回本身
            log.error("写退回日志失败：processId={}", processId, e);
        }

        return AjaxResult.success("已退回，该工序回到开发人员的「待完成」");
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
        // 自助式的组（数据组）不需要验收：组内成员点完成即结束（2026-09-20）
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
        int rows = fileDevProcessMapper.markProcessVerified(processId, targetStatus,
                SecurityUtils.getUsername(), currentNickName(), remark);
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

        // S3.5 第 2 项：这道工序验完了，看它所属任务的工序是不是也都验完了 ——
        // 是的话把任务推到「待结单」，它才会出现在开发组派发组长的「待我验收」里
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
     * 工序验收通过后推进所属任务（S3.5 第 2 项 / 2026-09-22）。
     * <p>
     * 任务下的工序全部 '2' → 任务 20 → 30（待结单），组长才能关掉它。
     * <p>
     * 为何需要这一步：以前 {@code finishTask} 只改任务、压根不碰工序，
     * 而两级验收都盯工序（一级看 status='1'、二级要求全部 '2'）——
     * 两边各说各话，任务就卡在中间。现在统一到「逐工序提交 → 逐工序验收」这一条口径上。
     */
    private void advanceTaskIfProcessesDone(FileDevProcess process)
    {
        Long taskId = process.getTaskId();
        if (taskId == null)
        {
            // 没有所属任务的工序（数据组的线、过渡期的老记录）不参与任务流转
            return;
        }
        int unfinished = sysDevTaskMapper.countUnfinishedByTaskId(taskId);
        if (unfinished > 0)
        {
            log.info("[AssignSvc] 任务 {} 尚有 {} 道工序未验收完，暂不推进", taskId, unfinished);
            return;
        }
        int rows = sysDevTaskMapper.markTaskToClose(taskId, SecurityUtils.getUsername());
        log.info("[AssignSvc] 任务 {} 工序已全部验收完毕 → 待结单（影响行数={}）", taskId, rows);
    }

    /* ================================================================
       上级（开发组派发组长）验收整条线（T27，2026-09-20）
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult verifyAssign(String assignId, boolean pass, String remark)
    {
        log.info("[AssignSvc] verifyAssign 入参 assignId={} pass={} remark={} 用户={}",
                assignId, pass, remark, curUserBrief());
        if (StringUtils.isEmpty(assignId))
        {
            return AjaxResult.error("派发记录ID不能为空");
        }
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            return AjaxResult.error("派发记录不存在");
        }
        if (!LEVEL_STAFF.equals(assign.getAssignLevel()))
        {
            return AjaxResult.error("只有人员级派发记录（一条线）才能做上级验收");
        }

        DevGroupEnum group = DevGroupEnum.of(assign.getGroupCode());
        if (group == null)
        {
            return AjaxResult.error("该派发记录的组无效：" + assign.getGroupCode());
        }
        // 数据组是顶层组、没有上级，过程验收完即这条线完成 —— 不走这里
        if (group.getParentCode() == null)
        {
            return AjaxResult.error("「" + group.getLabel() + "」是顶层组，它的线不需要上级验收");
        }

        // 权限：上级组的派发人员（即开发组派发组长）
        AjaxResult permCheck = checkDispatcherPermission(DevGroupEnum.of(group.getParentCode()));
        if (permCheck != null)
        {
            return permCheck;
        }

        if (assign.getUpperVerifyTime() != null)
        {
            return AjaxResult.error("该条线已由「" + assign.getUpperVerifyName() + "」验收过");
        }

        // 前置：这条线的过程必须已被组派发人员全部验收完
        int unfinished = fileDevProcessMapper.countUnfinishedByAssignId(assignId);
        if (unfinished > 0)
        {
            return AjaxResult.error("该条线还有 " + unfinished + " 个过程未验收完毕，暂不能验收");
        }

        if (!pass)
        {
            // 线级驳回要把整条线退回重做，语义上属于返工（T25），不在本次范围
            return AjaxResult.error("线级验收暂不支持驳回；如需返工请走临时派单");
        }

        int rows = fileAssignMapper.updateUpperVerify(assignId,
                SecurityUtils.getUsername(), currentNickName(), remark);
        if (rows == 0)
        {
            // where 带 upper_verify_time is null，走到这里说明并发下已被验收
            return AjaxResult.error("验收失败，该条线状态已变化，请刷新后重试");
        }

        // 整单完成 → 50 → 60
        AjaxResult finishResult = tryFinish(assign.getFileId(), remark);
        if (finishResult != null)
        {
            return finishResult;
        }
        return AjaxResult.success("已验收通过「" + DevLineEnum.labelOf(assign.getLineType()) + "」");
    }

    /* ================================================================
       T13 更换开发人员（2026-09-21）
       ================================================================ */

    /**
     * 把一条线上的人**原地换掉**。
     * <p>
     * 为什么不「删掉派发再新建一条」：过程记录挂在 {@code assign_id} 上，
     * 删记录会让过程变孤儿；而且已完成的工作会失去归属。
     * 原地换人既能达到「换个人做」的效果，又保住了历史。
     * <p>
     * 用户 2026-09-21 的原话：
     * 「底层派发人员派发到个人的时候，可以删除派发，再次派发给另一个人（记录到日志）。
     *   用来处理需要更换开发人员的情况。」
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

        // 6.1 非管理员只能换成本组成员 —— 与「派人」时的可选范围保持一致，
        //     否则等于给派发人员开了一个跨组调人的口子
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

        // 8. 写业务日志 —— 需求时间线要能看到「谁把谁换成了谁」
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
       T25 临时派单（返工，2026-09-21）
       ================================================================ */

    /**
     * 临时派单：把一条**已经跑完**的线重开一轮。
     * <p>
     * 用户 2026-09-21 的口径：「开发组线跑完后再开新线」——
     * 原先代码只会在派发时拦截并提示"请走临时派单"，而那个功能并不存在。
     * <p>
     * 只适用于开发组线（系统组 / 工业化组）：
     * 数据组线是自助式的，派到组即开工、完成即结束，没有返工机制。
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

        // 6. 返工后派给谁：不传就还是原来那个人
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

        // 7. 新建 rework 记录（原记录原样保留 —— 界面看得出这条线跑过一轮）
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
                // 返工点之前：这部分不用重做，连同附件与开发说明一起继承下来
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

        // 10. 业务日志 —— 需求时间线要看得出「从哪个过程重走、派给了谁」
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

   /* ================================================================
       T26 报告汇总视图（2026-09-21）
      ================================================================ */

  /**
   * 把一个需求下所有线的过程与附件汇总起来。
   * <p>
   * 只做组装，不新增 SQL：过程用 {@code selectByFileId} 一次捞出、
   * 派发记录用 {@code selectFileAssignList} 一次捞出，在内存里按 assignId 归位。
   */
  @Override
  public ReqReportVo getReqReport(String fileId)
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

      // 过程：一次查出，按 assignId 归位
      List<FileDevProcess> processes = fileDevProcessMapper.selectByFileId(fileId);
      Map<String, List<FileDevProcess>> byAssign = new HashMap<>();
      if (processes != null)
      {
          for (FileDevProcess p : processes)
          {
              byAssign.computeIfAbsent(p.getAssignId(), k -> new ArrayList<>()).add(p);
          }
      }

      // 线：人员级（staff）与返工级（rework）都算 —— 与整单完成判定同一口径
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

          List<FileDevProcess> ps = byAssign.get(a.getAssignId());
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
      整单完成判定（T27）
     ================================================================ */

    /**
     * 尝试把需求置为「已完成」（50 → 60）。
     * <p>
     * <b>判据</b>：所有**已派到组**的组都已做完 ——
     * 叶子组（系统组 / 工业化组 / 数据组）名下的每条线都完成；
     * 中间组（开发组）则看它名下**已派**的子组。
     * <p>
     * 「线完成」的含义：该线的过程全部被组派发人员验收完，
     * <b>并且</b>（若它是子组的线）已被开发组派发组长验收。
     *
     * @return 已流转则返回结果；未满足完成条件返回 {@code null}
     */
    private AjaxResult tryFinish(String fileId, String remark)
    {
        if (!canFinish(fileId))
        {
            return null;
        }
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.FINISH, remark);
        if (!isSuccess(flowResult))
        {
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
     * 某个**组级派发**是否已完成。
     * <p>
     * 中间组（开发组）递归看子组；叶子组看名下的 staff 线。
     * <p>
     * ⚠ 2026-09-28 修：中间组分支原来会「已派到组、但一个子组都没派」也算完成，
     * 导致「审核同时派了数据组 + 开发组，开发组还未往下派」时，
     * 数据组一点完成就把整个需求推到 60，开发组组长随即看不到它。
     * 现与叶子组同口径 —— 派到了组却还没派下去，活还没开工，不算完成。
     */
    private boolean isGroupDone(String fileId, FileAssign groupAssign)
    {
        List<DevGroupEnum> subs = DevGroupEnum.subGroupsOf(groupAssign.getGroupCode());
        if (!subs.isEmpty())
        {
            /*
             * 中间组（开发组）：递归看子组。
             *
             * 「未派发的子组不单独构成待办」（只派了系统组就只看系统组）—— 这条依然成立。
             * 但「**一个子组都没派**」是另一回事：那说明这单活还没分下去。
             * 刚派到开发组就是这个形态，不能算完成 ——
             * 与下面叶子组的「派到了组却还没派人」完全同构，两处必须同一口径。
             */
            int assignedSubCount = 0;
            for (DevGroupEnum sub : subs)
            {
                FileAssign subAssign = findGroupAssign(fileId, groupAssign.getVersionId(), sub.getCode());
                if (subAssign == null)
                {
                    continue;
                }
                assignedSubCount++;
                if (!isGroupDone(fileId, subAssign))
                {
                    return false;
                }
            }
            return assignedSubCount > 0;
        }

        List<FileAssign> staffs = findStaffAssigns(fileId, groupAssign.getAssignId());
        // 派到了组却还没派人 —— 这单活还没开工，不能算完成
        if (staffs.isEmpty())
        {
            return false;
        }
        for (FileAssign staffAssign : staffs)
        {
            if (!isLineDone(staffAssign))
            {
                return false;
            }
        }
        return true;
    }

    /** 某个组级记录名下的全部人员级派发（每条对应一条支线） */
    private List<FileAssign> findStaffAssigns(String fileId, String groupAssignId)
    {
        // 必须把返工线（rework）也算进来 —— 否则返工那条线做完了，
        // 「这组做完了吗」仍然只看到原本的 staff 线，需求回不到 60。
        List<FileAssign> list = fileAssignMapper.selectLineAssigns(fileId, groupAssignId);
        return list == null ? new ArrayList<>() : list;
    }

    /**
     * 一条线是否完成。
     * <p>
     * 两个条件：过程全部被组派发人员验收完 + （子组的线）已被上级验收。
     */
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
     * 组级派发（第 2 层）的权限校验。
     * <p>
     * <b>2026-09-20（方案 A）改</b>：查的是**该组派发人员的角色**，
     * 而不再是被派发方的线路标记角色。
     *
     * <p>原实现（{@code checkLinePermission}）要求「有该线路角色标记才能派发」，
     * 而销级派发是**审核**的职责 —— 于是审核要派发就得挂着业务组的角色，
     * 语义错位，实际效果是把审核直接拦住。
     *
     * <p>现在四个组各有**独立的派发人员角色**
     * （{@code dev_leader} / {@code system_leader} / {@code industrial_leader} / {@code data_leader}），
     * 与「开发人员池」的角色（{@code system} / {@code industrial} / {@code data}）分开。
     * 第 1 层由 Controller 的 {@code assign:group} 把关；这里管第 2 层。
     *
     * @param group 派出方所属的组（第 2 层即开发组）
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

    /**
     * 当前登录用户 + 角色的一行摘要（调试用）。
     * <p>
     * 派发类问题大多能从此看出：没有那个角色，后面所有分支都会返回空集合。
     */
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

    /** 用户列表压成 name(id) 形式 —— SysUser 没有可读的 toString，直接打会是一串地址 */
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
            // 列表里可能出现 null：MyBatis 对「整行没有任何列能映射到属性」的结果
            // 会塞一个 null 进 List（典型成因是 resultType + 下划线列名 + 未开驼峰映射）。
            // 日志本身不该因此崩掉，顺便把这个信号显式打出来。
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
     * 取当前版本ID。
     * <p>
     * 「当前版本」= 最新已归档版本（归档时由 {@code setCurrentVersion} 置位，
     * 见实施方案 §3.11），所以审核期间不会被未归档的新版本影响。
     * <p>
     * 取不到时返回 null —— 判重按 {@code version_id is null} 精确匹配，
     * 不会退化成「任意版本都算已派」。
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
     * 查某需求在**某个组 + 某个版本**上的最新组级派发记录。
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
     * 由支线反查它所属的组。
     * <p>
     * 映射靠 {@code roleKey}：{@code industrial_dev} / {@code industrial_test}
     * 两条支线共用 {@code industrial} 角色，因此都归工业化组。
     *
     * @return 对应的组；无匹配返回 null
     */
    private DevGroupEnum groupOfLine(DevLineEnum line)
    {
        // 用**成员角色**反查：industrial_dev / industrial_test 两条支线共用 industrial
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

    /**
     * 判断流转服务返回的结果是否成功
     */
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
