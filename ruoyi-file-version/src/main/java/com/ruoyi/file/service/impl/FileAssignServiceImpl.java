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
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileAssignService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 需求派发服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileAssignServiceImpl implements IFileAssignService
{
    /*
     * 线路编码（system / data / industrial）统一由 DevLineEnum 维护，
     * 不在这里再放一份常量 —— V1.4 加第三条线时就是这种“双份定义”
     * 最容易不一致（isValidLine / lineLabel 曾因此把数据组错叫成系统线）。
     */

    /** 派发层级：组级 */
    private static final String LEVEL_GROUP = "group";

    /** 派发层级：人员级 */
    private static final String LEVEL_STAFF = "staff";

    /** 过程状态：未开始 */
    private static final String PROCESS_NOT_STARTED = "0";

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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToGroups(String fileId, List<String> lineTypes, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        if (lineTypes == null || lineTypes.isEmpty())
        {
            return AjaxResult.error("请至少选择一条开发线路");
        }

        // 1. 去重（前端多选框理论上不会重复，但接口不应依赖调用方守规矩）
        List<String> distinct = new ArrayList<>(new java.util.LinkedHashSet<>(lineTypes));

        // 2. 逐条校验：线路合法 + 有该线路的派发权限。
        //    任一条不合法就整个请求失败，不做“部分成功”——
        //    一次提交的几条线是一个整体意图，半途而废比直接报错更难收拾。
        List<DevLineEnum> lines = new ArrayList<>();
        for (String lineType : distinct)
        {
            DevLineEnum line = DevLineEnum.of(lineType);
            if (line == null)
            {
                return AjaxResult.error("无效的开发线路：" + lineType);
            }
            AjaxResult permCheck = checkLinePermission(line);
            if (permCheck != null)
            {
                return permCheck;
            }
            lines.add(line);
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

        // 4. 同一线路不可重复派发到组（返工走的是 rework 层级，不占用本条判定）
        for (DevLineEnum line : lines)
        {
            FileAssign query = new FileAssign();
            query.setFileId(fileId);
            query.setLineType(line.getCode());
            if (fileAssignMapper.selectLatestGroupAssign(query) != null)
            {
                return AjaxResult.error("该需求已派发到「" + line.getLabel() + "」，请勿重复派发");
            }
        }

        // 5. 状态处理。
        //    40 已归档 → 50 开发中；已是 50（还有别的线在跑）则不再流转。
        //    60 已完成说明所有线都结束了，此时要新开线路应先走「临时派单」（T25），
        //    否则主线得从 60 退回 50，那是一个独立的动作，不该藏在派发里。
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
        for (DevLineEnum line : lines)
        {
            FileAssign assign = new FileAssign();
            assign.setAssignId(String.valueOf(IdUtil.getSnowflake().nextId()));
            assign.setFileId(fileId);
            assign.setLineType(line.getCode());
            assign.setAssignLevel(LEVEL_GROUP);
            assign.setAssignBy(SecurityUtils.getUsername());
            assign.setAssignByName(currentNickName());
            assign.setAssignTime(DateUtils.getNowDate());
            assign.setAssignRemark(remark);
            assign.setCreateBy(SecurityUtils.getUsername());
            fileAssignMapper.insertFileAssign(assign);
            assignedLabels.add(line.getLabel());
        }

        return AjaxResult.success("已派发到「" + String.join("」「", assignedLabels) + "」");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToStaff(String fileId, String lineType, Long devUserId, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        DevLineEnum line = DevLineEnum.of(lineType);
        if (line == null)
        {
            return AjaxResult.error("请选择开发线路（系统线或工业化线）");
        }
        if (devUserId == null)
        {
            return AjaxResult.error("请选择开发人员");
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

        // 2. 必须已由审核派发到组
        FileAssign groupQuery = new FileAssign();
        groupQuery.setFileId(fileId);
        groupQuery.setLineType(lineType);
        FileAssign groupAssign = fileAssignMapper.selectLatestGroupAssign(groupQuery);
        if (groupAssign == null)
        {
            return AjaxResult.error("该需求尚未派发到「" + line.getLabel() + "」，请先由审核派发到组");
        }

        // 3. 线路权限：派发人员只能派发本人所属线路（管理员不受限）
        AjaxResult permCheck = checkLinePermission(line);
        if (permCheck != null)
        {
            return permCheck;
        }

        // 4. 同一线路不重复派人（重新派发属于 T13 的职责）
        FileAssign staffQuery = new FileAssign();
        staffQuery.setFileId(fileId);
        staffQuery.setLineType(lineType);
        staffQuery.setAssignLevel(LEVEL_STAFF);
        List<FileAssign> staffList = fileAssignMapper.selectFileAssignList(staffQuery);
        if (staffList != null && !staffList.isEmpty())
        {
            return AjaxResult.error("「" + line.getLabel() + "」已派人，如需更换请使用重新派发");
        }

        // 5. 开发人员必须存在且启用
        SysUser devUser = sysUserMapper.selectUserById(devUserId);
        if (devUser == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(devUser.getStatus()))
        {
            return AjaxResult.error("开发人员「" + devUser.getNickName() + "」已停用，无法派发");
        }

        // 6. 写人员级派发记录
        String assignId = String.valueOf(IdUtil.getSnowflake().nextId());
        FileAssign staffAssign = new FileAssign();
        staffAssign.setAssignId(assignId);
        staffAssign.setFileId(fileId);
        staffAssign.setDevUserId(devUser.getUserId());
        staffAssign.setDevUserName(devUser.getUserName());
        staffAssign.setDevUserNickName(devUser.getNickName());
        staffAssign.setLineType(lineType);
        staffAssign.setAssignLevel(LEVEL_STAFF);
        staffAssign.setParentAssignId(groupAssign.getAssignId());
        staffAssign.setAssignBy(SecurityUtils.getUsername());
        staffAssign.setAssignByName(currentNickName());
        staffAssign.setAssignTime(DateUtils.getNowDate());
        staffAssign.setAssignRemark(remark);
        staffAssign.setCreateBy(SecurityUtils.getUsername());
        fileAssignMapper.insertFileAssign(staffAssign);

        // 7. 按线路模板生成全部过程记录（串行，起点均为「未开始」）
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

        return AjaxResult.success("已派发给「" + devUser.getNickName() + "」，"
                + line.getLabel() + "共 " + processes.size() + " 个过程");
    }

    @Override
    public List<SysUser> listDevUsers(String groupCode)
    {
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        if (group == null)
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

    /**
     * 线路权限校验：派发人员只能操作本人所属线路。
     * <p>
     * 规则：管理员不受限；否则需要拥有对应线路的角色标记
     * （{@code system} / {@code data} / {@code industrial}，
     * 由 T23 脚本第 3 节建立，数据组角色由 T32 建立）。
     * <p>
     * ⚠ 用 {@code getRoleKey()} 而不是 {@code getCode()}：
     * V1.4 把工业化线拆成两条支线后，线路与角色不再是 1:1。
     *
     * @param line 线路
     * @return 无权限时返回错误结果；有权限返回 null
     */
    /**
     * 组级派发的权限校验。
     * <p>
     * 2026-09-19 改：**不再要求操作者拥有被派发方的角色**。
     *
     * 原实现（{@code checkLinePermission}）要求「有该线路角色标记才能派发」，
     * 而组级派发是**审核**的职责 —— 于是审核要派发就得挂着三个业务组的角色，
     * 语义上是错位的：审核是「下单的人」，不该同时是「接单的组」。
     * 而且实际效果是审核被直接拦住，根本派不出去。
     *
     * 现在接口级的 {@code @PreAuthorize("@ss.hasPermi('system:file:assign:group')")}
     * 已经把「谁能派发到组」管住了，这里只保留管理员旁路供内部调用。
     *
     * @return 永远返回 null（保留方法以便日后加校验时有一处统一的落脚点）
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

    /*
     * 原 isValidLine / lineLabel 两个包装方法已删除（V1.4）：
     * 改为直接使用 DevLineEnum.of() / labelOf()，少一层间接，也不会出现
     * 「枚举加了一条线、包装方法忘了改」这类不一致。
     */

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
