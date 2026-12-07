package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.RequirementLifecycle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 提供需求提交、修改、上传审批和归档入口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
public class RequirementLifecycleController {
    private final RequirementLifecycle service;

    /**
     * 初始化需求流转接口依赖。
     * @param service 需求流转服务
     */
    public RequirementLifecycleController(RequirementLifecycle service) {
        this.service = service;
    }

    /**
     * 接收新需求附件及展示信息并提交审核。
     * @param file 需求附件
     * @param fileName 需求展示名
     * @param remark 可选需求备注
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 新需求的 ID 和名称
     */
    @PostMapping(value = "/req/submitNew", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    public AjaxResult submit(@RequestParam MultipartFile file, @RequestParam String fileName,
                             @RequestParam(required = false) String remark, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        var created = service.submit(file, fileName, remark, user, request.getRemoteAddr());
        return AjaxResult.success().with("fileId", created.getFileId()).with("fileName", created.getFileName());
    }

    /**
     * 修改待审核需求或重新提交已驳回需求。
     * @param fileId 需求 ID
     * @param file 可选替换附件
     * @param tags 可选的逗号分隔标签
     * @param remark 可选需求备注
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 提交结果
     */
    @PostMapping(value = "/req/submitChange", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('system:file:req:edit')")
    public AjaxResult edit(@RequestParam String fileId, @RequestParam(required = false) MultipartFile file,
                           @RequestParam(required = false) String tags, @RequestParam(required = false) String remark,
                           @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        service.edit(fileId, file, tags, remark, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 审核上传文件，通过时可选择直接归档。
     * @param input 上传审核表单
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 审核结果和可选的归档需求号
     */
    @PostMapping("/check")
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult review(@Valid @RequestBody ReviewInput input, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        String code = service.review(new RequirementLifecycle.Review(input.fileId(), input.checkResult(), input.remark(),
                input.targetPath(), input.mergeIntoFileId(), input.markNewFile()), user, request.getRemoteAddr());
        return code == null ? AjaxResult.success() : AjaxResult.success().with("reqCode", code).with("archiveMsg", "已归档");
    }

    /**
     * 将已审核需求归档到指定目录或并入现有需求。
     * @param input 需求归档表单
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 归档后的需求编号
     */
    @PostMapping("/req/archive")
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult archive(@Valid @RequestBody ArchiveInput input, @AuthenticationPrincipal CurrentUser user,
                              HttpServletRequest request) {
        String code = service.archive(new RequirementLifecycle.Archive(input.fileId(), input.targetPath(),
                input.mergeIntoFileId(), input.remark(), input.markNewFile()), user, request.getRemoteAddr());
        return AjaxResult.success().with("reqCode", code);
    }

    /**
     * 上传审核与可选的自动归档参数。
     * @author pigzhu
     */
    public record ReviewInput(@NotBlank String fileId, @NotBlank String checkResult, @NotBlank String remark,
                              String targetPath, String mergeIntoFileId, Boolean markNewFile) {}

    /**
     * 已审核需求的归档表单。
     * @author pigzhu
     */
    public record ArchiveInput(@NotBlank String fileId, String targetPath, String mergeIntoFileId,
                               String remark, Boolean markNewFile) {}
}
