package com.hengbao.common.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 从 Spring Security 上下文读取当前用户，为方法级鉴权表达式检查权限。
 * @author pigzhu
 */
@Component("ss")
public class PermissionService {
    /**
     * 检查当前已认证用户是否拥有指定权限。
     * @param permission 待检查的权限标识
     * @return 当前用户拥有权限时为 true
     */
    public boolean hasPermi(String permission) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof CurrentUser user
                && user.hasPermission(permission);
    }
}
