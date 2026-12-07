package com.hengbao.file.service;

import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.HomeSummaryMapper;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.util.PatternMatchUtils;

/**
 * 按当前用户的角色和工作身份汇总首页任务计数。
 * @author pigzhu
 */
@Service
public class HomeSummaryService {
    private final HomeSummaryMapper mapper;

    /**
     * 初始化首页统计依赖。
     * @param mapper 首页统计 Mapper
     */
    public HomeSummaryService(HomeSummaryMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 生成当前用户的首页角色概览和各工作身份的业务计数。
     * @param user 当前认证用户
     * @return 首页角色、身份及相关计数
     */
    public Map<String, Object> summary(CurrentUser user) {
        Map<String, Object> result = new LinkedHashMap<>();
        String role = role(user);
        result.put("role", role);
        if ("submitter".equals(role)) {
            FileRow filter = new FileRow();
            filter.getParams().put("onlyMine", user.account().getUserName());
            result.put("submitter", mapper.submitter(filter));
        } else if ("auditor".equals(role)) {
            result.put("auditor", mapper.auditor());
        }
        List<Identity> identities = Arrays.stream(Identity.values())
                .filter(identity -> hasRole(user, identity.role))
                .toList();
        result.put("identities", identities.stream().map(identity -> identity.code).toList());
        Map<String, Object> counts = new LinkedHashMap<>();
        for (Identity identity : identities) {
            counts.put(identity.code, counts(identity, user));
        }
        result.put("counts", counts);
        return result;
    }

    /**
     * 按开发、派发或数据接收身份查询对应业务计数。
     * @param identity 首页工作身份
     * @param user 当前认证用户
     * @return 该身份下各事项的计数
     */
    private Map<String, Long> counts(Identity identity, CurrentUser user) {
        return switch (identity) {
            case DEV_SYSTEM, DEV_INDUSTRIAL -> Map.of(
                    "todo", mapper.developerTasks(user.account().getUserId(), "0", null),
                    "toVerify", mapper.developerTasks(user.account().getUserId(), "1", null));
            case DISPATCH_SYSTEM, DISPATCH_INDUSTRIAL -> {
                String group = identity == Identity.DISPATCH_SYSTEM ? "system" : "industrial";
                long pending = mapper.pendingDispatch(group);
                long toVerify = mapper.upperVerify(group);
                yield Map.of("toAssign", pending, "toClose", toVerify, "toVerify", toVerify);
            }
            case DATA -> Map.of("toReceive", mapper.unreceived("data"), "received", mapper.received("data"));
        };
    }

    /**
     * 按账号和角色优先级确定首页展示角色。
     * @param user 当前认证用户
     * @return 开发、审批、提交或无对应角色的标识
     */
    private String role(CurrentUser user) {
        if (user.account().isAdmin()) {
            return "auditor";
        }
        if (List.of("develop", "system", "industrial", "data").stream().anyMatch(role -> hasRole(user, role))) {
            return "developer";
        }
        if (hasRole(user, "audit")) {
            return "auditor";
        }
        return hasRole(user, "bussiness") || hasRole(user, "tech") ? "submitter" : "none";
    }

    /**
     * 检查用户拥有指定角色，支持角色模式和管理员授权。
     * @param user 当前认证用户
     * @param role 待检查的角色标识
     * @return 存在匹配角色或管理员角色时为 true
     */
    private boolean hasRole(CurrentUser user, String role) {
        return user.roles().stream().anyMatch(assigned -> "admin".equals(assigned)
                || PatternMatchUtils.simpleMatch(assigned, role));
    }

    /**
     * 关联系统角色标识与首页使用的身份名称。
     * @author pigzhu
     */
    private enum Identity {
        DEV_SYSTEM("system", "devSystem"),
        DEV_INDUSTRIAL("industrial", "devIndustrial"),
        DATA("data", "data"),
        DISPATCH_SYSTEM("system_leader", "dispatchSystem"),
        DISPATCH_INDUSTRIAL("industrial_leader", "dispatchIndustrial");

        private final String role;
        private final String code;

        /**
         * 绑定权限角色与首页接口身份值。
         * @param role 权限角色标识
         * @param code 首页接口身份值
         */
        Identity(String role, String code) {
            this.role = role;
            this.code = code;
        }
    }
}
