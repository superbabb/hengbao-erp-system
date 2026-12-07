package com.hengbao.file.controller;

import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.service.RequirementReadService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

/**
 * 提供我的提交和审批中心查询，按页签返回审批或待派发数据。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/req")
public class RequirementReadController {
    private static final Set<String> SORT_COLUMNS = Set.of("sf.req_code", "sf.file_name", "sf.project_name", "sf.update_time");
    private final RequirementReadService requirements;

    /**
     * 初始化需求查询依赖。
     * @param requirements 需求查询服务
     */
    public RequirementReadController(RequirementReadService requirements) {
        this.requirements = requirements;
    }

    /**
     * 限定提交及审批查询可绑定的筛选条件。
     * @param binder Spring MVC 请求数据绑定器
     */
    @InitBinder
    void allowFilters(WebDataBinder binder) {
        binder.setAllowedFields("auditStatus", "fileName", "projectName",
                "params[auditTab]", "params[minAuditStatus]", "params[pageNum]", "params[pageSize]");
    }

    /**
     * 按当前用户的可见范围分页查询提交记录。
     * @param filter 需求查询条件
     * @param user 当前认证用户
     * @param request 携带分页及排序参数的 HTTP 请求
     * @return 提交记录分页结果
     */
    @GetMapping("/mySubmit/list")
    @PreAuthorize("@ss.hasPermi('system:file:req:mysubmit')")
    public TableDataInfo<FileRow> mySubmit(FileRow filter, @AuthenticationPrincipal CurrentUser user,
                                           HttpServletRequest request) {
        return PageRequest.from(request).query(SORT_COLUMNS, () -> requirements.mySubmit(filter, user));
    }

    /**
     * 按审批页签查询审批记录或待派发需求及组合。
     * @param filter 需求查询条件
     * @param auditTab 可选的审批页签
     * @param user 当前认证用户
     * @param request 携带分页及排序参数的 HTTP 请求
     * @return 所选页签的分页结果
     */
    @GetMapping("/auditCenter/list")
    @PreAuthorize("@ss.hasPermi('system:file:audit:center')")
    public TableDataInfo<FileRow> auditCenter(FileRow filter, @RequestParam(required = false) String auditTab,
                                              @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        if (auditTab != null) {
            filter.getParams().put("auditTab", auditTab);
        }
        PageRequest page = PageRequest.from(request);
        if ("toAssign".equals(filter.getParams().get("auditTab"))) {
            return page.slice(requirements.assignable(filter, user));
        }
        return page.query(SORT_COLUMNS, () -> requirements.auditCenter(filter, user));
    }
}
