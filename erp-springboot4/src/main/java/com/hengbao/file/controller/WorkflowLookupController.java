package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.mapper.WorkflowLookupMapper;
import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.PatternMatchUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供日志、审核和派发页面所需的人员及字典选项。
 * @author pigzhu
 */
@RestController
public class WorkflowLookupController {
    private static final Set<String> GROUPS = Set.of("system", "industrial", "data");
    private final WorkflowLookupMapper mapper;

    /**
     * 初始化工作流选项查询依赖。
     * @param mapper 工作流人员和字典 Mapper
     */
    public WorkflowLookupController(WorkflowLookupMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 查询文件操作人员选项。
     * @return 未删除账号的选择项
     */
    @GetMapping("/system/file/users")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult users() {
        return AjaxResult.success(mapper.users());
    }

    /**
     * 查询可选的作废审核人员。
     * @return 审核人员选择项
     */
    @GetMapping("/system/file/audit/users")
    @PreAuthorize("@ss.hasPermi('system:file:audit:list')")
    public AjaxResult auditors() {
        return AjaxResult.success(mapper.usersByRole("audit"));
    }

    /**
     * 按负责的组查询可接收派发的开发人员。
     * @param groupCode 派发组编码
     * @param user 当前认证用户
     * @return 对应组成员，组不存在或不可派发时为空列表
     */
    @GetMapping("/system/file/req/devUsers/{groupCode}")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult developers(@PathVariable String groupCode, @AuthenticationPrincipal CurrentUser user) {
        if (!GROUPS.contains(groupCode)) {
            return AjaxResult.success(List.of());
        }
        boolean allowed = user.account().isAdmin() || user.roles().stream()
                .anyMatch(role -> PatternMatchUtils.simpleMatch(role, groupCode + "_leader"));
        return AjaxResult.success(allowed ? mapper.usersByRole(groupCode) : List.of());
    }

    /**
     * 查询需求管理使用的业务标签字典。
     * @return 启用的业务标签
     */
    @GetMapping("/system/dict/data/type/sys_business_type")
    public AjaxResult businessTags() {
        return AjaxResult.success(mapper.businessTags());
    }
}
