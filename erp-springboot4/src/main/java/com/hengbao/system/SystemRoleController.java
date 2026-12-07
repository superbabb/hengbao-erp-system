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
 * 提供角色管理及角色成员分配接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/role")
public class SystemRoleController {
    private static final Set<String> SORTS = Set.of("r.role_id", "r.role_sort", "r.role_name", "r.create_time");
    private final SystemAdministration service;
    private final SystemDirectoryMapper directory;

    /**
     * 初始化系统角色管理依赖。
     * @param service 用户和角色管理服务
     * @param directory 查询 Mapper
     */
    public SystemRoleController(SystemAdministration service, SystemDirectoryMapper directory) {
        this.service = service;
        this.directory = directory;
    }

    /**
     * 分页查询可管理角色。
     * @param roleName 可选的角色名称搜索词
     * @param roleKey 可选的角色标识搜索词
     * @param status 可选的角色状态
     * @param actor 当前认证用户
     * @param request 分页请求
     * @return 角色分页结果
     */
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    public TableDataInfo<SystemRole> list(@RequestParam(required = false) String roleName,
                                          @RequestParam(required = false) String roleKey,
                                          @RequestParam(required = false) String status,
                                          @AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        var access = SystemAdministration.access(actor, "system:role:list");
        return PageRequest.from(request).query(SORTS, () -> directory.roles(access, null, roleName, roleKey, status));
    }

    /**
     * 获取指定角色资料。
     * @param roleId 角色 ID
     * @param actor 当前认证用户
     * @return 角色详情
     */
    @GetMapping("/{roleId}")
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    public AjaxResult detail(@PathVariable long roleId, @AuthenticationPrincipal CurrentUser actor) {
        return AjaxResult.success(service.visibleRole(SystemAdministration.access(actor, "system:role:query"), roleId));
    }

    /**
     * 新增角色。
     * @param input 新增角色表单
     * @param actor 当前认证用户
     * @return 新增结果
     */
    @PostMapping
    @PreAuthorize("@ss.hasPermi('system:role:add')")
    public AjaxResult create(@Valid @RequestBody RoleInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.saveRole(actor, input, true);
        return AjaxResult.success();
    }

    /**
     * 修改角色信息。
     * @param input 角色修改表单
     * @param actor 当前认证用户
     * @return 更新结果
     */
    @PutMapping
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    public AjaxResult update(@Valid @RequestBody RoleInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.saveRole(actor, input, false);
        return AjaxResult.success();
    }

    /**
     * 删除尚未分配的角色。
     * @param roleIds 逗号分隔的角色 ID
     * @param actor 当前认证用户
     * @return 删除结果
     */
    @DeleteMapping("/{roleIds}")
    @PreAuthorize("@ss.hasPermi('system:role:remove')")
    public AjaxResult delete(@PathVariable List<Long> roleIds, @AuthenticationPrincipal CurrentUser actor) {
        service.deleteRoles(actor, roleIds);
        return AjaxResult.success();
    }

    /**
     * 切换指定角色的启用状态。
     * @param input 角色 ID 和目标状态
     * @param actor 当前认证用户
     * @return 更新结果
     */
    @PutMapping("/changeStatus")
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    public AjaxResult changeStatus(@Valid @RequestBody StatusInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.changeRoleStatus(actor, input.roleId(), input.status());
        return AjaxResult.success();
    }

    /**
     * 分页查询已分配给角色的用户。
     * @param roleId 角色 ID
     * @param userName 可选的登录账号搜索词
     * @param phonenumber 可选的手机号码搜索词
     * @param actor 当前认证用户
     * @param request 分页请求
     * @return 已分配用户分页结果
     */
    @GetMapping("/authUser/allocatedList")
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    public TableDataInfo<Account> allocated(@RequestParam long roleId, @RequestParam(required = false) String userName,
                                            @RequestParam(required = false) String phonenumber,
                                            @AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        return members(roleId, userName, phonenumber, actor, request, true);
    }

    /**
     * 分页查询尚未分配给角色的用户。
     * @param roleId 角色 ID
     * @param userName 可选的登录账号搜索词
     * @param phonenumber 可选的手机号码搜索词
     * @param actor 当前认证用户
     * @param request 分页请求
     * @return 未分配用户分页结果
     */
    @GetMapping("/authUser/unallocatedList")
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    public TableDataInfo<Account> unallocated(@RequestParam long roleId, @RequestParam(required = false) String userName,
                                              @RequestParam(required = false) String phonenumber,
                                              @AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        return members(roleId, userName, phonenumber, actor, request, false);
    }

    /**
     * 取消指定用户的角色授权。
     * @param input 角色 ID 和用户 ID
     * @param actor 当前认证用户
     * @return 取消结果
     */
    @PutMapping("/authUser/cancel")
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    public AjaxResult cancel(@Valid @RequestBody MemberInput input, @AuthenticationPrincipal CurrentUser actor) {
        service.changeMembers(actor, input.roleId(), List.of(input.userId()), false);
        return AjaxResult.success();
    }

    /**
     * 为多个用户分配指定角色。
     * @param roleId 角色 ID
     * @param userIds 逗号分隔的用户 ID
     * @param actor 当前认证用户
     * @return 分配结果
     */
    @PutMapping("/authUser/selectAll")
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    public AjaxResult selectAll(@RequestParam long roleId, @RequestParam List<Long> userIds,
                                @AuthenticationPrincipal CurrentUser actor) {
        service.changeMembers(actor, roleId, userIds, true);
        return AjaxResult.success();
    }

    /**
     * 校验角色可见性并查询相应的用户列表。
     * @param roleId 角色 ID
     * @param userName 可选的登录账号搜索词
     * @param phonenumber 可选的手机号码搜索词
     * @param actor 当前认证用户
     * @param request 分页请求
     * @param allocated 是否查询已分配的用户
     * @return 角色成员分页结果
     */
    private TableDataInfo<Account> members(long roleId, String userName, String phonenumber, CurrentUser actor,
                                         HttpServletRequest request, boolean allocated) {
        var access = SystemAdministration.access(actor, "system:role:list");
        service.visibleRole(access, roleId);
        return PageRequest.from(request).query(Set.of(),
                () -> directory.users(access, userName, phonenumber, null, roleId, allocated));
    }

    /**
     * 角色新增和编辑表单接受的字段。
     * @author pigzhu
     */
    public record RoleInput(Long roleId, @NotBlank @Size(max = 30) String roleName,
                            @NotBlank @Pattern(regexp = "[a-zA-Z0-9_:-]{1,100}") String roleKey,
                            @NotNull Integer roleSort, @NotNull @Pattern(regexp = "[01]") String status,
                            @Size(max = 500) String remark, List<Long> menuIds) {}

    /**
     * 角色启用和停用表单。
     * @author pigzhu
     */
    public record StatusInput(@NotNull Long roleId, @NotNull @Pattern(regexp = "[01]") String status) {}

    /**
     * 用户角色关联的请求参数。
     * @author pigzhu
     */
    public record MemberInput(@NotNull Long roleId, @NotNull Long userId) {}
}
