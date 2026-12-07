package com.hengbao.common.security;

import com.hengbao.system.Account;
import java.util.Set;

/**
 * 保存当前会话的账号、角色、权限和会话标识。
 * @author pigzhu
 */
public record CurrentUser(Account account, Set<String> roles, Set<String> permissions, String sessionId) {
    /**
     * 检查当前用户拥有指定权限或全局权限。
     * @param permission 待检查的权限标识
     * @return 拥有权限时为 true
     */
    public boolean hasPermission(String permission) {
        return permissions.contains("*:*:*") || permissions.contains(permission);
    }
}
