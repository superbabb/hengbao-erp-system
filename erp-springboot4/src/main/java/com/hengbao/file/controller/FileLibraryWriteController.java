package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.FileLibraryChanges;
import com.hengbao.file.service.FileLibraryChanges.UploadInput;
import com.hengbao.file.service.FileVersionChanges;
import com.hengbao.file.service.FileVersionChanges.Mutation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 提供文件库上传、目录、标签和版本写操作。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
public class FileLibraryWriteController {
    private final FileLibraryChanges library;
    private final FileVersionChanges versions;

    /**
     * 初始化文件库写接口依赖。
     * @param library 文件库写服务
     * @param versions 文件版本写服务
     */
    public FileLibraryWriteController(FileLibraryChanges library, FileVersionChanges versions) {
        this.library = library;
        this.versions = versions;
    }

    /**
     * 在目标目录下新建文件夹。
     * @param input 新建目录表单
     * @param user 当前认证用户
     * @return 新建结果
     */
    @PostMapping("/folder")
    @PreAuthorize("@ss.hasPermi('system:file:new_folder')")
    public AjaxResult folder(@RequestBody FolderInput input, @AuthenticationPrincipal CurrentUser user) {
        String path = input.params() == null ? null : input.params().parentPath();
        library.folder(input.fileName(), new UploadInput(input.parentId(), path, input.projectName(),
                input.remark(), tags(input.tags()), false), user);
        return AjaxResult.success();
    }

    /**
     * 批量上传文件并按原序报告每个文件的结果。
     * @param files 文件批次
     * @param parentId 可选的父目录 ID
     * @param parentPath 父目录逻辑路径
     * @param projectName 项目名称
     * @param remark 文件备注
     * @param tags 文件标签
     * @param isFolder 是否保留相对目录
     * @param retryUpload 是否允许跳过已上传文件
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 逐文件上传结果
     */
    @PostMapping(value = {"/upload/batch", "/upload/batchInDirectory"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('system:file:upload')")
    public AjaxResult upload(@RequestParam List<MultipartFile> files, @RequestParam(required = false) String parentId,
                             @RequestParam(defaultValue = "/") String parentPath,
                             @RequestParam(required = false) String projectName, @RequestParam(required = false) String remark,
                             @RequestParam(required = false) List<String> tags, @RequestParam(defaultValue = "false") boolean isFolder,
                             @RequestParam(name = "params[retryUpload]", defaultValue = "false") boolean retryUpload,
                             @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        var input = new UploadInput(parentId, parentPath, projectName, remark, tags(tags), retryUpload);
        List<AjaxResult> results = files.stream().map(file -> {
            try {
                return library.upload(file, input, isFolder, user, request.getRemoteAddr());
            } catch (ServiceException exception) {
                return AjaxResult.error(exception.getMessage());
            }
        }).toList();
        return AjaxResult.success(results);
    }

    /**
     * 上传指定需求的新版附件。
     * @param fileId 文件 ID
     * @param file 上传文件
     * @param versionDesc 版本说明
     * @param tags 逗号分隔标签
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 新版本序号和审核标记
     */
    @PostMapping(value = "/upload/version", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('system:file:version')")
    public AjaxResult uploadVersion(@RequestParam String fileId, @RequestParam MultipartFile file,
                                    @RequestParam(required = false) String versionDesc, @RequestParam(required = false) String tags,
                                    @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return versions.upload(fileId, file, versionDesc, tags, user, request.getRemoteAddr());
    }

    /**
     * 替换归档件并保留原有历史版本。
     * @param fileId 归档需求 ID
     * @param file 新的附件内容
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 新版本和改绑派发数量
     */
    @PostMapping(value = "/{fileId}/replace", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult replace(@PathVariable String fileId, @RequestParam MultipartFile file,
                              @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return versions.replaceArchived(fileId, file, user, request.getRemoteAddr());
    }

    /**
     * 调整文件或文件夹的逻辑目录。
     * @param fileId 文件或目录 ID
     * @param targetPath 目标父目录路径
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 移动结果
     */
    @PutMapping("/move/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:move')")
    public AjaxResult move(@PathVariable String fileId, @RequestParam String targetPath,
                           @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        library.move(fileId, targetPath, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 查询文件当前有效标签。
     * @param fileId 文件 ID
     * @return 标签列表
     */
    @GetMapping("/tag/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    public AjaxResult fileTags(@PathVariable String fileId) {
        return AjaxResult.success(library.tags(fileId));
    }

    /**
     * 设置当前文件或目录的标签。
     * @param fileId 文件或目录 ID
     * @param input 标签列表表单
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 保存结果
     */
    @PutMapping("/tag/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    public AjaxResult tagFile(@PathVariable String fileId, @RequestBody TagInput input,
                              @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        library.tag(fileId, tags(input.tags()), user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 查询指定版本的标签。
     * @param versionId 版本 ID
     * @return 版本级标签值
     */
    @GetMapping("/tag/version/{versionId}")
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    public AjaxResult versionTags(@PathVariable String versionId) {
        return AjaxResult.success(versions.tags(versionId));
    }

    /**
     * 设置指定版本的标签。
     * @param versionId 版本 ID
     * @param input 标签表单
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 保存结果
     */
    @PutMapping("/tag/version/{versionId}")
    @PreAuthorize("@ss.hasPermi('system:file:tag')")
    public AjaxResult tagVersion(@PathVariable String versionId, @RequestBody TagInput input,
                                 @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        versions.tag(versionId, tags(input.tags()), user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 作废指定文件记录。
     * @param fileIds 文件 ID 列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 作废结果
     */
    @PutMapping("/invalid/{fileIds}")
    @PreAuthorize("@ss.hasPermi('system:file:invalid')")
    public AjaxResult invalidate(@PathVariable List<String> fileIds, @AuthenticationPrincipal CurrentUser user,
                                 HttpServletRequest request) {
        library.changeValidity(fileIds, false, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 恢复已作废的文件记录。
     * @param fileIds 文件 ID 列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 恢复结果
     */
    @PutMapping("/restore/{fileIds}")
    @PreAuthorize("@ss.hasPermi('system:file:invalid')")
    public AjaxResult restore(@PathVariable List<String> fileIds, @AuthenticationPrincipal CurrentUser user,
                              HttpServletRequest request) {
        library.changeValidity(fileIds, true, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 删除指定文件或文件夹。
     * @param fileIds 一个或多个文件 ID
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 删除结果
     */
    @DeleteMapping({"/{fileIds}", "/batch/{fileIds}", "/folder/{fileIds}"})
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    public AjaxResult remove(@PathVariable List<String> fileIds, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        library.remove(fileIds, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 批量删除请求体指定的文件。
     * @param fileIds 一个或多个文件 ID
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 删除结果
     */
    @PostMapping("/batchRemove")
    @PreAuthorize("@ss.hasPermi('system:file:remove')")
    public AjaxResult removeBatch(@RequestBody List<String> fileIds, @AuthenticationPrincipal CurrentUser user,
                                  HttpServletRequest request) {
        library.remove(fileIds, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 恢复指定历史版本。
     * @param versionIds 版本 ID 列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 恢复结果
     */
    @PutMapping("/version/restore/{versionIds}")
    @PreAuthorize("@ss.hasPermi('system:file:version:restore')")
    public AjaxResult restoreVersion(@PathVariable List<String> versionIds, @AuthenticationPrincipal CurrentUser user,
                                     HttpServletRequest request) {
        versions.mutate(versionIds, Mutation.RESTORE, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 作废指定历史版本。
     * @param versionIds 版本 ID 列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 作废结果
     */
    @PutMapping("/version/invalid/{versionIds}")
    @PreAuthorize("@ss.hasPermi('system:file:version:invalid')")
    public AjaxResult invalidateVersion(@PathVariable List<String> versionIds, @AuthenticationPrincipal CurrentUser user,
                                        HttpServletRequest request) {
        versions.mutate(versionIds, Mutation.INVALIDATE, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 删除指定历史版本。
     * @param versionIds 版本 ID 列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 删除结果
     */
    @DeleteMapping("/version/{versionIds}")
    @PreAuthorize("@ss.hasPermi('system:file:version:remove')")
    public AjaxResult deleteVersions(@PathVariable List<String> versionIds, @AuthenticationPrincipal CurrentUser user,
                                     HttpServletRequest request) {
        versions.mutate(versionIds, Mutation.DELETE, user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 指定生效版本。
     * @param versionId 目标版本
     * @param fileId 所属需求
     * @param user 当前认证用户
     * @return 设置结果
     */
    @PutMapping("/version/set/{versionId}/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:version:set')")
    public AjaxResult setCurrent(@PathVariable String versionId, @PathVariable String fileId,
                                 @AuthenticationPrincipal CurrentUser user) {
        versions.current(fileId, versionId, user);
        return AjaxResult.success();
    }

    /**
     * 为可选的标签字段提供空列表。
     * @param labels 表单标签
     * @return 去除空值后的标签
     */
    private static List<String> tags(List<String> labels) {
        return labels == null ? List.of() : labels.stream().filter(java.util.Objects::nonNull).toList();
    }

    /**
     * 文件夹创建表单。
     * @author pigzhu
     */
    public record FolderInput(String fileName, String projectName, String parentId, String remark, List<String> tags,
                              ParentParameters params) {}

    /**
     * 文件夹创建所用的父目录参数。
     * @author pigzhu
     */
    public record ParentParameters(String parentPath) {}

    /**
     * 文件或版本的标签表单。
     * @author pigzhu
     */
    public record TagInput(List<String> tags) {}
}
