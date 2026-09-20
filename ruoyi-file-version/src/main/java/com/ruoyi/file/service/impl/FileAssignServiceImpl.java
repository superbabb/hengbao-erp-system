package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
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
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileAssignService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.IFileVersionService;
import com.ruoyi.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 需求派发服务实现
 *
 * <h3>三层派发（V1.6，2026-09-20）</h3>
 *
 * <pre>
 *   第 1 层  审核 → 数据组 / 开发组            assignToGroups
 *   第 2 层  开发组派发组长 → 系统组 / 工业化组  assignToSubGroups
 *   第 3 层  各组派发人员 → 具体开发者          assignToStaff
 * </pre>
 *
 * <p>流程原文（{@code doc/新建 文本文档.txt}）：审核（E2）派向
 * {@code F1 数据组用户} 或 {@code G1 开发组用户}；开发组（G2）再派向
 * {@code H1 系统组} 或 {@code I1 工业化组}；最后由各组派发人员派人到具体开发者。
 * <p>
 * <b>V1.4 曾把「开发组用户」解释成三个组的合称</b>（实施方案 §5 Q33），
 * 于是审核越过开发组直接打到系统组／工业化组 —— V1.6 恢复这一层。
 *
 * <h3>落库形状</h3>
 *
 * <pre>
 *   层级   group_code            line_type   parent_assign_id
 *   第 1 层 data / develop       空          空
 *   第 2 层 system / industrial  空          第 1 层的 develop 记录
 *   第 3 层 所属组               具体支线     所属组的记录
 * </pre>
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileAssignServiceImpl implements IFileAssignService
{
    /*
     * 线路编码（system / data / industrial）统一由 DevLineEnum 维护，
     * 组编码与层级统一由 DevGroupEnum 维护，不在这里再放一份常量 ——
     * 这种“双份定义”最容易不一致（isValidLine / lineLabel 曾因此把数据组错叫成系统线）。
     */

    /** 派发层级：组级（第 1、2 层都是派到「组」，用 group_code 区分是哪一层） */
    private static final String LEVEL_GROUP = "group";

    /** 派发层级：人员级（第 3 层） */
    private static final String LEVEL_STAFF = "staff";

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

        // 4. 第 2 层的前提：审核已经把这个需求派到「开发组」
        FileAssign parentAssign = null;
        if (!topLevel)
        {
            parentAssign = findGroupAssign(fileId, versionId, DevGroupEnum.DEVELOP.getCode());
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
            assignedLabels.add(group.getLabel());
        }

        return AjaxResult.success("已派发到「" + String.join("」「", assignedLabels) + "」");
    }

    /* ================================================================
       第 3 层：组派发人员派人到具体开发者
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToStaff(String fileId, List<String> lineTypes, List<Long> devUserIds, String remark)
    {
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
            if (groupAssign == null)
            {
                return AjaxResult.error("该需求尚未派发到「" + group.getLabel()
                        + "」，请先派发到组");
            }

            // 权限：只能派本组的支线（管理员不受限）
            AjaxResult permCheck = checkStaffPermission(group);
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
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        // 只有「有下辖组」的组才有待分派清单 —— 数据组直接派人，没有这一层
        if (group == null || group.subGroups().isEmpty())
        {
            return new ArrayList<>();
        }
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getRoleKey()))
        {
            return new ArrayList<>();
        }
        return fileAssignMapper.selectGroupPendingList(groupCode);
    }

    @Override
    public List<SysUser> listDevUsers(String groupCode)
    {
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        if (group == null)
        {
            return new ArrayList<>();
        }
        // 开发组是中间层，它自己没有支线、也不直接派人 —— 派人发生在子组那一层
        if (!group.subGroups().isEmpty())
        {
            return new ArrayList<>();
        }
        // 组权限：派发人员只能看到本人所属组的开发人员。
        // 用 roleKey：工业化组名下两条支线共用 industrial 角色，人员是同一批，
        // 所以按“组”而不是按“支线”取人员。
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getRoleKey()))
        {
            return new ArrayList<>();
        }
        return fileAssignMapper.selectUsersByRoleKey(group.getRoleKey());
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
        if (userId == null)
        {
            return new ArrayList<>();
        }
        return fileDevProcessMapper.selectMyTasks(userId, status);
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
        if (StringUtils.isEmpty(processId))
        {
            return AjaxResult.error("过程ID不能为空");
        }
        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("过程不存在");
        }
        // 只能完成派给自己的过程 —— 否则验收人会看到一个不是他派的人提交的东西
        if (!SecurityUtils.getUserId().equals(process.getDevUserId()))
        {
            return AjaxResult.error("只能完成派给本人的过程");
        }
        // 只有「未开始」能提交；已提交的应当等验收，已完成的不用再动
        if (!PROCESS_NOT_STARTED.equals(process.getStatus()))
        {
            return AjaxResult.error("该过程已提交，等待派发人员验收");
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

        int rows = fileDevProcessMapper.markProcessFinished(processId, attachPath, attachName, remark);
        if (rows == 0)
        {
            // markProcessFinished 的 where 带 status='0'，走到这里说明并发下状态已被改过
            return AjaxResult.error("提交失败，该过程状态已变化，请刷新后重试");
        }
        return AjaxResult.success("已提交，等待派发人员验收");
    }

    /* ================================================================
       派发人员：验收过程（T27，2026-09-20 本次实现）
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult verifyProcess(String processId, boolean pass, String remark)
    {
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
        AjaxResult permCheck = checkStaffPermission(group);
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

        // 全部已派支线的过程都到「已完成」→ 主线 50 → 60（由流转服务 CAS 保证幂等）
        int unfinished = fileDevProcessMapper.countUnfinishedByFileId(process.getFileId());
        if (unfinished == 0)
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(
                    process.getFileId(), ReqActionEnum.FINISH, remark);
            if (!isSuccess(flowResult))
            {
                return flowResult;
            }
            return AjaxResult.success("已验收通过 —— 该需求所有开发支线均已完成");
        }
        return AjaxResult.success("已验收通过");
    }

    /* ================================================================
       权限校验
       ================================================================ */

    /**
     * 组级派发的权限校验。
     * <p>
     * 2026-09-19 改：**不再要求操作者拥有被派发方的角色**。
     *
     * <p>原实现（{@code checkLinePermission}）要求「有该线路角色标记才能派发」，
     * 而组级派发是**审核**的职责 —— 于是审核要派发就得挂着三个业务组的角色，
     * 语义上是错位的：审核是「下单的人」，不该同时是「接单的组」。
     * 而且实际效果是审核被直接拦住，根本派不出去。
     *
     * <p>现在接口级的 {@code @PreAuthorize} 已经把「谁能派到这一层」管住了：
     * 第 1 层 {@code system:file:assign:group}（审核）、
     * 第 2 层 {@code system:file:assign:team}（{@code dev_leader}）。
     * 这里保留方法是为了日后加校验时有一处统一的落脚点。
     *
     * @return 永远返回 null
     */
    private AjaxResult checkGroupPermission(DevGroupEnum group)
    {
        // 权限由 Controller 的 @PreAuthorize 把关，这里不再按角色拦截
        return null;
    }

    /**
     * 人员级派发的权限校验：操作者必须**属于这个组**。
     * <p>
     * 与组级不同，派人确实只能由本组的人来做 —— 别的组不该动本组的需求。
     * 按确认的方案，「组派发人员」这个身份靠现有角色认定：
     * 有 system / data / industrial 角色的人就是对应组的派发人员。
     *
     * @param group 要操作的组
     * @return 无权限时返回错误结果；有权限返回 null
     */
    private AjaxResult checkStaffPermission(DevGroupEnum group)
    {
        if (SecurityUtils.isAdmin())
        {
            return null;
        }
        if (SecurityUtils.hasRole(group.getRoleKey()))
        {
            return null;
        }
        return AjaxResult.error("无权操作「" + group.getLabel() + "」的需求，仅限该组的派发人员操作");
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
        return line == null ? null : DevGroupEnum.ofRole(line.getRoleKey());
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
