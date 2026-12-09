package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.service.IFileVersionService;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 派发共享工具：权限校验、用户摘要、版本与组级派发查询、常量。 */
@Slf4j
@Component
public class AssignSupport
{
    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    // 线路编码由 DevLineEnum 维护，组编码与层级由 DevGroupEnum 维护，此处不重复定义常量

    /** 派发层级：组级（第 1、2 层都是派到「组」，用 group_code 区分是哪一层） */
    public static final String LEVEL_GROUP = "group";

    /** 派发层级：人员级（第 3 层） */
    public static final String LEVEL_STAFF = "staff";

    /** 派发层级：返工级（临时派单开出来的线） */
    public static final String LEVEL_REWORK = "rework";

    /** 过程状态：未开始（驳回退回后也回到这里） */
    public static final String PROCESS_NOT_STARTED = "0";

    /** 过程状态：待验收（开发人员已提交，等派发人员确认） */
    public static final String PROCESS_PENDING_VERIFY = "1";

    /** 过程状态：已完成（派发人员验收通过） */
    public static final String PROCESS_FINISHED = "2";

    /** 过程状态：已作废 / 不适用 */
    public static final String PROCESS_VOID = "9";

    /** 组工业化包工序编码：提交时必须填包名 */
    public static final String PROCESS_CODE_PACKAGE = "ind_package";

    /**
     * 「不适用」工序备注前缀。
     * <p>
     * 与历史「任务被强行关闭」留下的作废工序区分：那批靠 verify_remark 识别，
     * 本批靠 dev_remark 前缀。前端据此显示「不适用」而非「已作废」。
     */
    public static final String NOT_APPLICABLE_MARK = "【不适用】";

    /** 任务已结单（sys_dev_task.task_status） */
    public static final String TASK_CLOSED = "40";

    /** 版本升级自动作废工序的备注 */
    public static final String VERSION_VOID_MARK = "【不适用】版本升级自动作废：新版本已派发";

    /** 版本升级自动通过工序的验收备注 */
    public static final String VERSION_PASS_MARK = "需求表已升版，原待验收工序自动通过";

    /** 自动验收的操作人标识（按此值筛选可找出所有自动通过的工序） */
    public static final String VERSION_AUTO_VERIFY_BY = "system";

    /** 自动验收的操作人显示名 */
    public static final String VERSION_AUTO_VERIFY_NAME = "版本升级自动通过";

    /** 无需求表任务的工序归属占位前缀（与 SysDevTaskServiceImpl 保持一致） */
    public static final String NO_FILE_KEY_PREFIX = "NOFILE:";

    /**
     * 无需求表任务在待分派列表里的合成身份前缀。
     * 这类任务没有 sys_file_assign 行，用 {@code TASK:<taskId>} 与真实派发记录区分。
     */
    public static final String TASK_ID_PREFIX = "TASK:";

    /**
     * 组合在待分派列表里的合成身份前缀。
     * 组合派发不写 sys_file_assign，用 {@code COMBO:<comboId>} 区分。
     */
    public static final String COMBO_ID_PREFIX = "COMBO:";

    /**
     * 工业化单在终止入口里的合成身份前缀。
     * 终止只结束这张单已有的任务，不关闭该版本的组级派发。
     */
    public static final String ORDER_ID_PREFIX = "ORDER:";

    /** 这条线是否自助式（不需要派人 / 验收）：所属组的 requiresStaff() 为 false */
    public boolean isSelfServiceLine(FileDevProcess process)
    {
        DevGroupEnum group = groupOfLine(DevLineEnum.of(process.getLineType()));
        return group != null && !group.requiresStaff();
    }

    /** 未指定人的过程能否由当前用户认领：必须是其所在组的过程 */
    public boolean canClaimProcess(FileDevProcess process)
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
     * 标记当前事务只能回滚。
     * <p>
     * {@code @Transactional} 只在抛异常时回滚，方法以 {@code AjaxResult.error} 正常返回时
     * 已执行的写操作会被提交；多张表循环中途失败时用它避免留下半成品。
     */
    public void markRollbackOnly()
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

    /** 这道工序是否被派发人员标记为「不适用」（结束本线时跳过的后续工序） */
    public boolean isNotApplicable(FileDevProcess p)
    {
        return p != null && p.getDevRemark() != null && p.getDevRemark().startsWith(NOT_APPLICABLE_MARK);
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
    public AjaxResult checkDispatcherPermission(DevGroupEnum group)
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
    public String curUserBrief()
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
    public List<String> briefUsers(List<SysUser> users)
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

    /**
     * 取当前版本 ID（最新已归档版本）。
     * <p>
     * 取不到时返回 null；判重按 {@code version_id is null} 精确匹配。
     */
    public String currentVersionId(String fileId)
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
    public FileAssign findGroupAssign(String fileId, String versionId, String groupCode)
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
    public DevGroupEnum groupOfLine(DevLineEnum line)
    {
        // 用成员角色反查
        return line == null ? null : DevGroupEnum.ofMemberRole(line.getRoleKey());
    }

    /**
     * 当前登录用户的昵称；取不到时退化为登录名
     */
    public String currentNickName()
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
    public boolean isSuccess(AjaxResult result)
    {
        if (result == null)
        {
            return false;
        }
        Object code = result.get(AjaxResult.CODE_TAG);
        return code != null && "200".equals(String.valueOf(code));
    }
}
