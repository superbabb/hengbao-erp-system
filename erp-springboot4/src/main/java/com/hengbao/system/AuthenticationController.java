package com.hengbao.system;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.common.security.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供登录、用户信息、菜单路由和注销接口。
 * @author pigzhu
 */
@RestController
public class AuthenticationController {
    private final AuthenticationService authentication;
    private final AccountMapper accounts;
    private final MenuRoutes routes;
    private final SessionService sessions;

    /**
     * 初始化认证接口的账号、路由和会话依赖。
     * @param authentication 认证服务
     * @param accounts 账号查询 Mapper
     * @param routes 菜单路由服务
     * @param sessions 会话服务
     */
    public AuthenticationController(AuthenticationService authentication, AccountMapper accounts,
                                    MenuRoutes routes, SessionService sessions) {
        this.authentication = authentication;
        this.accounts = accounts;
        this.routes = routes;
        this.sessions = sessions;
    }

    /**
     * 验证提交的账号和密码，成功后返回令牌。
     * @param input 登录请求体
     * @param request 用于读取客户端 IP 的 HTTP 请求
     * @return 顶层 token 字段携带 JWT 的成功响应
     * @throws ServiceException 登录校验失败
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginRequest input, HttpServletRequest request) {
        String token = authentication.login(input.username(), input.password(), request.getRemoteAddr());
        return AjaxResult.success().with("token", token);
    }

    /**
     * 获取当前账号资料、角色权限和密码提示状态。
     * @param user 当前认证用户
     * @return 包含用户信息及密码状态的响应
     */
    @GetMapping("/getInfo")
    public AjaxResult info(@AuthenticationPrincipal CurrentUser user) {
        Account account = user.account();
        return AjaxResult.success().with("user", profile(account))
                .with("roles", user.roles()).with("permissions", user.permissions())
                .with("isDefaultModifyPwd", authentication.needsInitialPasswordChange(account))
                .with("isPasswordExpired", authentication.isPasswordExpired(account));
    }

    /**
     * 获取当前账号可用的前端菜单路由。
     * @param user 当前认证用户
     * @return 包含路由树的响应
     */
    @GetMapping("/getRouters")
    public AjaxResult routers(@AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(routes.forAccount(user.account()));
    }

    /**
     * 删除当前会话并返回退出结果。
     * @param user 当前认证用户
     * @return 退出成功响应
     */
    @PostMapping("/logout")
    public AjaxResult logout(@AuthenticationPrincipal CurrentUser user) {
        sessions.delete(user.sessionId());
        return new AjaxResult(200, "退出成功");
    }

    /**
     * 组装前端用户资料，按需补充部门名称。
     * @param account 待转换的账号
     * @return 用户基本资料及可选部门信息
     */
    private Map<String, Object> profile(Account account) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("userId", account.getUserId());
        result.put("deptId", account.getDeptId());
        result.put("userName", account.getUserName());
        result.put("nickName", account.getNickName());
        result.put("avatar", account.getAvatar());
        result.put("email", account.getEmail());
        result.put("phonenumber", account.getPhonenumber());
        result.put("sex", account.getSex());
        result.put("status", account.getStatus());
        result.put("admin", account.isAdmin());
        String department = account.getDeptId() == null ? null : accounts.departmentName(account.getDeptId());
        result.put("dept", department == null ? null : Map.of("deptName", department));
        return result;
    }

    /**
     * 承载账号密码登录请求。
     * @author pigzhu
     */
    public record LoginRequest(String username, String password) {}
}
