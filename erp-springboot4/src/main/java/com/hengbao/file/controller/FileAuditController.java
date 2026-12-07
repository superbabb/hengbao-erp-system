package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileAuditRow;
import com.hengbao.file.mapper.FileAuditMapper;
import com.hengbao.file.service.FileInvalidationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

/**
 * 提供文件与版本作废申请和审批接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/audit")
public class FileAuditController {
    private static final Set<String> SORTS = Set.of("a.create_time", "a.update_time", "a.project_name",
            "a.version_number", "a.apply_user_nick_name", "a.apply_reason", "a.audit_status", "a.audit_remark");
    private final FileAuditMapper mapper;
    private final FileInvalidationService service;

    /**
     * 初始化作废审批接口依赖。
     * @param mapper 作废记录 Mapper
     * @param service 作废申请服务
     */
    public FileAuditController(FileAuditMapper mapper, FileInvalidationService service) {
        this.mapper = mapper;
        this.service = service;
    }

    /**
     * 限定作废记录的查询字段。
     * @param binder 请求数据绑定器
     */
    @InitBinder
    void allowFilters(WebDataBinder binder) {
        binder.setAllowedFields("fileId", "fileName", "applyUserId", "auditUserId", "auditStatus",
                "params[beginTime]", "params[endTime]");
    }

    /**
     * 分页查询用户可审核的作废申请。
     * @param filter 作废申请筛选条件
     * @param user 当前认证用户
     * @param request 分页请求
     * @return 作废申请分页结果
     */
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:file:audit:list')")
    public TableDataInfo<FileAuditRow> list(FileAuditRow filter, @AuthenticationPrincipal CurrentUser user,
                                           HttpServletRequest request) {
        if (!user.account().isAdmin()) {
            filter.setAuditUserId(user.account().getUserId());
        }
        return PageRequest.from(request).query(SORTS, () -> mapper.list(filter));
    }

    /**
     * 查询指定作废申请的详情。
     * @param auditId 申请 ID
     * @return 申请详情
     */
    @GetMapping("/{auditId}")
    @PreAuthorize("@ss.hasPermi('system:file:audit:query')")
    public AjaxResult detail(@PathVariable String auditId) {
        return AjaxResult.success(mapper.detail(auditId));
    }

    /**
     * 查询指定文件最近一次作废申请。
     * @param fileId 文件 ID
     * @return 最近一条作废申请
     */
    @GetMapping("/file/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:audit:query')")
    public AjaxResult byFile(@PathVariable String fileId) {
        return AjaxResult.success(mapper.latest(fileId));
    }

    /**
     * 提交文件或版本作废申请。
     * @param input 作废申请表单
     * @param user 当前认证用户
     * @param request 用于记录请求来源的 HTTP 请求
     * @return 作废申请提交结果
     */
    @PostMapping
    @PreAuthorize("@ss.hasPermi('system:file:audit:add')")
    public AjaxResult apply(@Valid @RequestBody ApplyInput input, @AuthenticationPrincipal CurrentUser user,
                            HttpServletRequest request) {
        service.apply(input.fileId(), input.versionId(), input.auditUserId(), input.applyReason(), user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 通过或驳回指定的作废申请。
     * @param auditId 申请 ID
     * @param auditStatus 审批结果
     * @param auditRemark 审批意见
     * @param user 当前认证用户
     * @param request 用于记录请求来源的 HTTP 请求
     * @return 审批结果
     */
    @PutMapping("/audit/{auditId}")
    @PreAuthorize("@ss.hasPermi('system:file:audit:audit')")
    public AjaxResult review(@PathVariable String auditId, @RequestParam String auditStatus,
                             @RequestParam(required = false) String auditRemark,
                             @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        service.review(auditId, auditStatus, auditRemark, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 提交作废申请所需的文件、审核人和原因。
     * @author pigzhu
     */
    public record ApplyInput(@NotBlank String fileId, String versionId, @NotNull Long auditUserId,
                             @NotBlank @Size(max = 500) String applyReason) {}
}
