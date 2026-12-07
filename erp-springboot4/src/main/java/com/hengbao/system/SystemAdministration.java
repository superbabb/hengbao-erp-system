package com.hengbao.system;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.system.SystemDirectoryMapper.Access;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 执行用户和角色管理，校验数据范围并维护授权关联。
 * @author pigzhu
 */
@Service
public class SystemAdministration {
    private static final long ADMIN_ID = 1L;
    private static final Pattern PASSWORD = Pattern.compile("(?=.*[0-9])(?=.*[a-zA-Z])(?=.*[^a-zA-Z0-9]).{6,20}");
    private final AccountMapper accounts;
    private final SystemDirectoryMapper directory;
    private final SystemRoleMapper roles;
    private final PasswordEncoder passwords;

    /**
     * 初始化系统管理依赖。
     * @param accounts 用户 Mapper
     * @param directory 数据范围查询 Mapper
     * @param roles 角色 Mapper
     * @param passwords 密码编码器
     */
    public SystemAdministration(AccountMapper accounts, SystemDirectoryMapper directory, SystemRoleMapper roles,
                                PasswordEncoder passwords) {
        this.accounts = accounts;
        this.directory = directory;
        this.roles = roles;
        this.passwords = passwords;
    }

    /**
     * 从认证信息构建当前管理操作的数据范围参数。
     * @param actor 当前认证用户
     * @param permission 当前接口权限
     * @return 可信的查询条件
     */
    static Access access(CurrentUser actor, String permission) {
        return new Access(actor.account().getUserId(), actor.account().isAdmin(), permission);
    }

    /**
     * 返回用户表单所需的账号资料、可选角色和已分配角色。
     * @param actor 当前认证用户
     * @param id 可选的用户 ID
     * @param authorization 是否查询授权表单
     * @return 表单数据
     */
    public AjaxResult userDetails(CurrentUser actor, Long id, boolean authorization) {
        Access access = access(actor, "system:user:query");
        var options = directory.roles(access, null, null, null, null).stream()
                .filter(role -> !role.isAdmin() || Long.valueOf(ADMIN_ID).equals(id)).toList();
        if (id == null) {
            return AjaxResult.success().with("roles", options);
        }
        Account user = visibleUser(access, id);
        var assigned = roles.userRoleIds(id);
        if (!authorization) {
            return AjaxResult.success(user).with("roles", options).with("roleIds", assigned);
        }
        var selected = new HashSet<>(assigned);
        return AjaxResult.success().with("user", user).with("roles",
                options.stream().map(role -> RoleOption.from(role, selected.contains(role.getRoleId()))).toList());
    }

    /**
     * 按数据范围查询指定角色。
     * @param access 操作人及接口权限
     * @param roleId 角色 ID
     * @return 角色资料
     */
    public SystemRole visibleRole(Access access, long roleId) {
        var results = directory.roles(access, roleId, null, null, null);
        if (results.isEmpty()) {
            throw new ServiceException("角色不存在或无权访问");
        }
        return results.getFirst();
    }

    /**
     * 创建或编辑用户及其角色分配。
     * @param actor 当前认证用户
     * @param input 用户表单
     * @param create 是否为新增
     */
    @Transactional
    public void saveUser(CurrentUser actor, SystemUserController.UserInput input, boolean create) {
        Access access = access(actor, create ? "system:user:add" : "system:user:edit");
        Account previous = create ? null : lockUser(actor, access, input.userId());
        var user = new Account();
        user.setUserId(previous == null ? null : previous.getUserId());
        String name = input.userName() != null ? input.userName().trim() : previous == null ? null : previous.getUserName();
        if (name == null || name.isBlank()) {
            throw new ServiceException("请输入登录账号");
        }
        user.setUserName(name);
        user.setNickName(input.nickName().trim());
        user.setPhonenumber(input.phonenumber());
        user.setEmail(input.email());
        user.setSex(input.sex());
        user.setStatus(input.status());
        user.setRemark(input.remark());
        if (input.deptId() != null) {
            if (directory.visibleDepartment(access, input.deptId()) == null) {
                throw new ServiceException("部门不存在或无权访问");
            }
            user.setDeptId(input.deptId());
        } else if (create && !access.admin()) {
            Long deptId = actor.account().getDeptId();
            if (deptId == null || directory.visibleDepartment(access, deptId) == null) {
                throw new ServiceException("请选择可管理的部门");
            }
            user.setDeptId(deptId);
        }
        if (directory.countUserConflicts(user) != 0) {
            throw new ServiceException("登录账号、手机或邮箱已存在");
        }
        if (create) {
            user.setPassword(encodePassword(input.password()));
            user.setDelFlag("0");
            user.setCreateBy(actor.account().getUserName());
            user.setCreateTime(new Date());
            accounts.insert(user);
        } else {
            user.setUpdateBy(actor.account().getUserName());
            user.setUpdateTime(new Date());
            accounts.updateById(user);
        }
        if (input.roleIds() != null) {
            replaceRoles(actor, access, user.getUserId(), input.roleIds());
        }
    }

    /**
     * 将可管理的非当前账号标记为已删除，并清除关联。
     * @param actor 当前认证用户
     * @param ids 待删除的用户 ID
     */
    @Transactional
    public void deleteUsers(CurrentUser actor, List<Long> ids) {
        Access access = access(actor, "system:user:remove");
        for (long id : distinctIds(ids)) {
            if (id == access.userId()) {
                throw new ServiceException("当前用户不能删除");
            }
            lockUser(actor, access, id);
            roles.clearUserRoles(id);
            roles.clearUserPosts(id);
            accounts.update(null, Wrappers.<Account>lambdaUpdate().eq(Account::getUserId, id)
                    .set(Account::getDelFlag, "2"));
        }
    }

    /**
     * 重置账号密码并更新改密时间。
     * @param actor 当前认证用户
     * @param userId 目标用户 ID
     * @param password 新密码
     */
    @Transactional
    public void resetPassword(CurrentUser actor, Long userId, String password) {
        var user = lockUser(actor, access(actor, "system:user:resetPwd"), userId);
        var now = new Date();
        accounts.update(null, Wrappers.<Account>lambdaUpdate().eq(Account::getUserId, user.getUserId())
                .set(Account::getPassword, encodePassword(password)).set(Account::getPwdUpdateDate, now)
                .set(Account::getUpdateBy, actor.account().getUserName()).set(Account::getUpdateTime, now));
    }

    /**
     * 启用或停用账号。
     * @param actor 当前认证用户
     * @param id 目标用户 ID
     * @param status 新状态
     */
    @Transactional
    public void changeUserStatus(CurrentUser actor, Long id, String status) {
        lockUser(actor, access(actor, "system:user:edit"), id);
        accounts.update(null, Wrappers.<Account>lambdaUpdate().eq(Account::getUserId, id)
                .set(Account::getStatus, status).set(Account::getUpdateBy, actor.account().getUserName())
                .set(Account::getUpdateTime, new Date()));
    }

    /**
     * 保存用户的完整角色分配。
     * @param actor 当前认证用户
     * @param id 目标用户 ID
     * @param roleIds 角色 ID 列表
     */
    @Transactional
    public void authorizeUser(CurrentUser actor, Long id, List<Long> roleIds) {
        Access access = access(actor, "system:user:edit");
        lockUser(actor, access, id);
        replaceRoles(actor, access, id, roleIds);
    }

    /**
     * 创建或更新角色基本资料，按需保存明确提交的菜单。
     * @param actor 当前认证用户
     * @param input 角色表单
     * @param create 是否为新增
     */
    @Transactional
    public void saveRole(CurrentUser actor, SystemRoleController.RoleInput input, boolean create) {
        Access access = access(actor, create ? "system:role:add" : "system:role:edit");
        if (!create) {
            lockRole(actor, access, input.roleId());
        }
        var role = new SystemRole();
        role.setRoleId(create ? null : input.roleId());
        role.setRoleName(input.roleName().trim());
        role.setRoleKey(input.roleKey().trim());
        if ("admin".equalsIgnoreCase(role.getRoleKey())) {
            throw new ServiceException("角色标识为系统保留值");
        }
        role.setRoleSort(input.roleSort());
        role.setStatus(input.status());
        role.setRemark(input.remark());
        if (roles.countConflicts(role) != 0) {
            throw new ServiceException("角色名称或标识已存在");
        }
        if (create) {
            role.setDataScope("1");
            role.setDelFlag("0");
            role.setCreateBy(actor.account().getUserName());
            role.setCreateTime(new Date());
            roles.insert(role);
        } else {
            role.setUpdateBy(actor.account().getUserName());
            role.setUpdateTime(new Date());
            roles.updateById(role);
        }
        if (input.menuIds() != null && !input.menuIds().isEmpty()) {
            if (!access.admin()) {
                throw new ServiceException("无权修改角色菜单");
            }
            roles.clearRoleMenus(role.getRoleId());
            for (long menuId : distinctIds(input.menuIds())) {
                if (roles.assignMenu(role.getRoleId(), menuId) == 0) {
                    throw new ServiceException("菜单不存在");
                }
            }
        }
    }

    /**
     * 删除未分配给用户的角色及其菜单、部门关联。
     * @param actor 当前认证用户
     * @param ids 待删除的角色 ID
     */
    @Transactional
    public void deleteRoles(CurrentUser actor, List<Long> ids) {
        Access access = access(actor, "system:role:remove");
        for (long id : distinctIds(ids)) {
            lockRole(actor, access, id);
            if (roles.countMembers(id) > 0) {
                throw new ServiceException("角色已分配，不能删除");
            }
            roles.clearRoleMenus(id);
            roles.clearRoleDepartments(id);
            roles.update(null, Wrappers.<SystemRole>lambdaUpdate().eq(SystemRole::getRoleId, id)
                    .set(SystemRole::getDelFlag, "2"));
        }
    }

    /**
     * 更新角色启停状态。
     * @param actor 当前认证用户
     * @param id 角色 ID
     * @param status 新状态
     */
    @Transactional
    public void changeRoleStatus(CurrentUser actor, Long id, String status) {
        lockRole(actor, access(actor, "system:role:edit"), id);
        roles.update(null, Wrappers.<SystemRole>lambdaUpdate().eq(SystemRole::getRoleId, id)
                .set(SystemRole::getStatus, status).set(SystemRole::getUpdateBy, actor.account().getUserName())
                .set(SystemRole::getUpdateTime, new Date()));
    }

    /**
     * 为角色批量增加用户或取消用户授权。
     * @param actor 当前认证用户
     * @param roleId 角色 ID
     * @param userIds 目标用户 ID
     * @param assign 是否新增分配
     */
    @Transactional
    public void changeMembers(CurrentUser actor, Long roleId, List<Long> userIds, boolean assign) {
        Access access = access(actor, "system:role:edit");
        var ids = distinctIds(userIds);
        for (long userId : ids) {
            lockUser(actor, access, userId);
        }
        lockRole(actor, access, roleId);
        for (long userId : ids) {
            if (assign) {
                roles.assign(userId, roleId);
            } else {
                roles.unassign(userId, roleId);
            }
        }
    }

    /**
     * 查找操作人数据范围内的用户。
     * @param access 操作人及当前接口权限
     * @param id 目标用户 ID
     * @return 用户资料
     */
    private Account visibleUser(Access access, long id) {
        var user = directory.visibleUser(access, id);
        if (user == null) {
            throw new ServiceException("用户不存在或无权访问");
        }
        return user;
    }

    /**
     * 校验目标用户可受操作并锁定主表记录。
     * @param actor 当前认证用户
     * @param access 当前接口数据范围
     * @param id 目标用户 ID
     * @return 可操作的用户资料
     */
    private Account lockUser(CurrentUser actor, Access access, Long id) {
        checkTarget(id, "用户");
        if (directory.lockUser(id) == null) {
            throw new ServiceException("用户不存在");
        }
        var user = visibleUser(access, id);
        if (!access.admin()) {
            for (long roleId : roles.userRoleIds(id)) {
                checkRolePermissions(actor, roleId);
            }
        }
        return user;
    }

    /**
     * 校验目标角色可受操作并锁定主表记录。
     * @param actor 当前认证用户
     * @param access 当前接口数据范围
     * @param id 目标角色 ID
     */
    private void lockRole(CurrentUser actor, Access access, Long id) {
        checkTarget(id, "角色");
        if (roles.lock(id) == null) {
            throw new ServiceException("角色不存在");
        }
        visibleRole(access, id);
        checkRolePermissions(actor, id);
    }

    /**
     * 检查操作人能够管理角色当前持有的权限。
     * @param actor 当前认证用户
     * @param roleId 目标角色 ID
     */
    private void checkRolePermissions(CurrentUser actor, long roleId) {
        if (!actor.account().isAdmin() && (roleId == ADMIN_ID || roles.rolePermissions(roleId).stream()
                .flatMap(value -> Arrays.stream(value.split(","))).map(String::trim).filter(value -> !value.isEmpty())
                .anyMatch(permission -> !actor.hasPermission(permission)))) {
            throw new ServiceException("无权管理该角色");
        }
    }

    /**
     * 校验并替换用户角色关联。
     * @param actor 当前认证用户
     * @param access 当前接口数据范围
     * @param userId 目标用户 ID
     * @param roleIds 新的角色 ID 列表
     */
    private void replaceRoles(CurrentUser actor, Access access, long userId, List<Long> roleIds) {
        var ids = distinctIds(roleIds);
        for (long roleId : ids) {
            lockRole(actor, access, roleId);
        }
        roles.clearUserRoles(userId);
        ids.forEach(roleId -> roles.assign(userId, roleId));
    }

    /**
     * 校验普通用户或角色的操作目标。
     * @param id 目标 ID
     * @param label 目标类型
     */
    private static void checkTarget(Long id, String label) {
        if (id == null || id < 1) {
            throw new ServiceException(label + "编号无效");
        }
        if (id == ADMIN_ID) {
            throw new ServiceException("不允许操作超级管理员" + label);
        }
    }

    /**
     * 将非空 ID 去重并按锁定顺序排列。
     * @param ids 待处理的 ID
     * @return 已排序的 ID 列表
     */
    private static List<Long> distinctIds(Collection<Long> ids) {
        if (ids == null || ids.stream().anyMatch(Objects::isNull)) {
            throw new ServiceException("编号参数有误");
        }
        return ids.stream().distinct().sorted().toList();
    }

    /**
     * 校验密码格式并计算密码散列。
     * @param password 明文密码
     * @return BCrypt 密码散列
     */
    private String encodePassword(String password) {
        if (password == null || !PASSWORD.matcher(password).matches()) {
            throw new ServiceException("密码须为 6–20 位，包含字母、数字和特殊符号");
        }
        return passwords.encode(password);
    }

    /**
     * 用户授权表单中的角色选项及选中状态。
     * @author pigzhu
     */
    public record RoleOption(Long roleId, String roleName, String roleKey, Integer roleSort, String status,
                             String remark, boolean flag, boolean admin) {
        /**
         * 将角色转换为授权表单选项。
         * @param role 角色资料
         * @param assigned 是否已分配
         * @return 角色选项
         */
        static RoleOption from(SystemRole role, boolean assigned) {
            return new RoleOption(role.getRoleId(), role.getRoleName(), role.getRoleKey(), role.getRoleSort(),
                    role.getStatus(), role.getRemark(), assigned, role.isAdmin());
        }
    }
}
