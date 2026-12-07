package com.hengbao.system;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供用户管理、密码重置及角色分配接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/user")
public class SystemUserController {
    private static final Set<String> SORTS = Set.of("u.user_id", "u.user_name", "u.create_time");
    private final SystemAdministration service;
    private final SystemDirectoryMapper directory;

    /**
     * 初始化系统用户管理依赖。
     * @param service 用户和角色管理服务
     * @param directory 账号查询 Mapper
     */
    public SystemUserController(SystemAdministration service, SystemDirectoryMapper directory) {
        this.service = service;
        this.directory = directory;
    }

    /**
     * 分页查询可管理用户。
     * @param userName 可选的账号搜索词
     * @param phonenumber 可选的手机号码搜索词
     * @param status 可选的用户状态
     * @param actor 当前认证用户
     * @param request 分页请求
     * @return 用户分页结果
     */
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:user:list')")
    public TableDataInfo<Account> list(@RequestParam(required = false) String userName,
                                       @RequestParam(required = false) String phonenumber,
                                       @RequestParam(required = false) String status,
                                       @AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        var access = SystemAdministration.access(actor, "system:user:list");
        return PageRequest.from(request).query(SORTS,
                () -> directory.users(access, userName, phonenumber, status, null, false));
    }

    /**
     * 获取用户表单详情或新增时的角色选项。
     * @param userId 可选的用户 ID
     * @param actor 当前认证用户
     * @return 账号资料和角色选项
     */
    @GetMapping({"", "/", "/{userId}"})
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    public AjaxResult detail(@PathVariable(required = false) Long userId, @AuthenticationPrincipal CurrentUser actor) {
        return service.userDetails(actor, userId, false);
    }

    /**
     * 创建用户并保存其角色分配。
     * @param input 新增用户表单
     * @param actor 当前认证用户
     * @return 新增结果
     */
    @PostMapping
    @PreAuthorize("@ss.hasPermi('system:user:add')")
    public AjaxResult create(@Valid @RequestBody UserInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.saveUser(actor, input, true);
        return AjaxResult.success();
    }

    /**
     * 更新用户资料及提交的角色分配。
     * @param input 用户修改表单
     * @param actor 当前认证用户
     * @return 更新结果
     */
    @PutMapping
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    public AjaxResult update(@Valid @RequestBody UserInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.saveUser(actor, input, false);
        return AjaxResult.success();
    }

    /**
     * 删除指定用户。
     * @param userIds 逗号分隔的用户 ID
     * @param actor 当前认证用户
     * @return 删除结果
     */
    @DeleteMapping("/{userIds}")
    @PreAuthorize("@ss.hasPermi('system:user:remove')")
    public AjaxResult delete(@PathVariable List<Long> userIds, @AuthenticationPrincipal CurrentUser actor) {
        service.deleteUsers(actor, userIds);
        return AjaxResult.success();
    }

    /**
     * 重置指定用户的密码。
     * @param input 用户 ID 和新密码
     * @param actor 当前认证用户
     * @return 重置结果
     */
    @PutMapping("/resetPwd")
    @PreAuthorize("@ss.hasPermi('system:user:resetPwd')")
    public AjaxResult resetPassword(@Valid @RequestBody PasswordInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.resetPassword(actor, input.userId(), input.password());
        return AjaxResult.success();
    }

    /**
     * 切换指定用户的启用状态。
     * @param input 用户 ID 和目标状态
     * @param actor 当前认证用户
     * @return 更新结果
     */
    @PutMapping("/changeStatus")
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    public AjaxResult changeStatus(@Valid @RequestBody StatusInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.changeUserStatus(actor, input.userId(), input.status());
        return AjaxResult.success();
    }

    /**
     * 获取指定用户的角色授权选项。
     * @param userId 用户 ID
     * @param actor 当前认证用户
     * @return 用户与带选中标记的角色列表
     */
    @GetMapping("/authRole/{userId}")
    @PreAuthorize("@ss.hasPermi('system:user:query')")
    public AjaxResult authorization(@PathVariable long userId, @AuthenticationPrincipal CurrentUser actor) {
        return service.userDetails(actor, userId, true);
    }

    /**
     * 保存指定用户的角色分配。
     * @param userId 用户 ID
     * @param roleIds 逗号分隔的角色 ID，空列表用于清除分配
     * @param actor 当前认证用户
     * @return 授权结果
     */
    @PutMapping("/authRole")
    @PreAuthorize("@ss.hasPermi('system:user:edit')")
    public AjaxResult authorize(@RequestParam long userId, @RequestParam(defaultValue = "") List<Long> roleIds,
                                @AuthenticationPrincipal CurrentUser actor) {
        service.authorizeUser(actor, userId, roleIds);
        return AjaxResult.success();
    }

    /**
     * 用户新增和编辑表单接受的字段。
     * @author pigzhu
     */
    public record UserInput(Long userId, Long deptId, @Size(max = 30) String userName,
                            @NotBlank @Size(max = 30) String nickName, String password,
                            @Size(max = 11) String phonenumber, @Size(max = 50) String email,
                            @Pattern(regexp = "[012]") String sex, @NotNull @Pattern(regexp = "[01]") String status,
                            @Size(max = 500) String remark, List<Long> roleIds) {}

    /**
     * 管理员重置目标账号密码的表单。
     * @author pigzhu
     */
    public record PasswordInput(@NotNull Long userId, @NotBlank @Size(max = 20) String password) {}

    /**
     * 用户启用和停用表单。
     * @author pigzhu
     */
    public record StatusInput(@NotNull Long userId, @NotNull @Pattern(regexp = "[01]") String status) {}
}
