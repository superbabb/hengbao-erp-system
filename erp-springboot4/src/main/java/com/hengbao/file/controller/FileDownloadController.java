package com.hengbao.file.controller;

import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.FileDownloadService;
import com.hengbao.file.service.FileDownloadService.Transfer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供文件、历史版本和批量压缩包下载。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/download")
public class FileDownloadController {
    private final FileDownloadService downloads;

    /**
     * 初始化附件下载接口依赖。
     * @param downloads 附件下载服务
     */
    public FileDownloadController(FileDownloadService downloads) {
        this.downloads = downloads;
    }

    /**
     * 下载文件当前版本或目录压缩包。
     * @param fileId 文件或目录 ID
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @param response 下载响应
     * @throws IOException 附件传输失败
     */
    @GetMapping("/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:download')")
    public void file(@PathVariable String fileId, @AuthenticationPrincipal CurrentUser user,
                     HttpServletRequest request, HttpServletResponse response) throws IOException {
        send(downloads.file(fileId), user, request, response);
    }

    /**
     * 下载指定历史版本。
     * @param versionId 版本 ID
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @param response 下载响应
     * @throws IOException 附件传输失败
     */
    @GetMapping("/version/{versionId}")
    @PreAuthorize("@ss.hasPermi('system:file:version:download')")
    public void version(@PathVariable String versionId, @AuthenticationPrincipal CurrentUser user,
                        HttpServletRequest request, HttpServletResponse response) throws IOException {
        send(downloads.version(versionId), user, request, response);
    }

    /**
     * 将所选文件和目录打包下载。
     * @param input 待打包的文件 ID
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @param response ZIP 下载响应
     * @throws IOException ZIP 传输失败
     */
    @PostMapping("/batch")
    @PreAuthorize("@ss.hasPermi('system:file:batchDownload')")
    public void batch(@RequestBody BatchInput input, @AuthenticationPrincipal CurrentUser user,
                      HttpServletRequest request, HttpServletResponse response) throws IOException {
        send(downloads.archive(input.fileIds() == null ? List.of() : input.fileIds(), "文件打包下载.zip"), user, request, response);
    }

    /**
     * 设置下载响应头并流式写出附件。
     * @param transfer 附件下载元数据
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @param response 下载响应
     * @throws IOException 附件传输失败
     */
    void send(Transfer transfer, CurrentUser user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType(transfer.zip() ? "application/zip" : MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(transfer.name(), StandardCharsets.UTF_8).build().toString());
        response.setHeader("X-Content-Type-Options", "nosniff");
        downloads.write(transfer, response.getOutputStream(), user, request.getRemoteAddr());
    }

    /**
     * 批量下载选中的文件和目录。
     * @author pigzhu
     */
    public record BatchInput(List<String> fileIds) {}
}
