package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.DevTaskReportService;
import com.hengbao.file.service.SoftwareTaskDocuments;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供需求报告、工序附件及软件开发任务书下载。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
@RequiredArgsConstructor
public class DevTaskReportController {
    private final DevTaskReportService reports;
    private final FileDownloadController downloads;
    private final SoftwareTaskDocuments documents;

    /**
     * 查询需求或单个任务的工序报告。
     * @param fileId 需求 ID
     * @param taskId 可选的任务 ID
     * @return 工序报告
     */
    @GetMapping("/req/report/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult report(@PathVariable String fileId, @RequestParam(required = false) Long taskId) {
        return AjaxResult.success(reports.report(fileId, taskId));
    }

    /**
     * 下载当前或已归档轮次的工序附件。
     * @param processId 工序 ID
     * @param user 当前认证用户
     * @param request 请求信息
     * @param response 附件响应
     * @throws IOException 读取或发送附件失败
     */
    @GetMapping("/req/report/attach/{processId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public void processAttachment(@PathVariable String processId, @AuthenticationPrincipal CurrentUser user,
                                   HttpServletRequest request, HttpServletResponse response) throws IOException {
        downloads.send(reports.processAttachment(processId), user, request, response);
    }

    /**
     * 打包需求下的工序附件。
     * @param fileId 需求 ID
     * @param user 当前认证用户
     * @param request 请求信息
     * @param response ZIP 响应
     * @throws IOException 读取或发送附件失败
     */
    @GetMapping("/req/report/download/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public void reportZip(@PathVariable String fileId, @AuthenticationPrincipal CurrentUser user,
                          HttpServletRequest request, HttpServletResponse response) throws IOException {
        downloads.send(reports.requirementZip(fileId), user, request, response);
    }

    /**
     * 打包任务的工序附件。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @param request 请求信息
     * @param response ZIP 响应
     * @throws IOException 读取或发送附件失败
     */
    @GetMapping("/req/task/attachZip/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public void taskZip(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user,
                        HttpServletRequest request, HttpServletResponse response) throws IOException {
        downloads.send(reports.taskZip(taskId, false), user, request, response);
    }

    /**
     * 打包任务的关联需求表及工序附件。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @param request 请求信息
     * @param response ZIP 响应
     * @throws IOException 读取或发送附件失败
     */
    @GetMapping("/req/task/allAttachZip/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public void allTaskAttachments(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user,
                                   HttpServletRequest request, HttpServletResponse response) throws IOException {
        downloads.send(reports.taskZip(taskId, true), user, request, response);
    }

    /**
     * 下载任务自身的附件。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @param request 请求信息
     * @param response 附件响应
     * @throws IOException 读取或发送附件失败
     */
    @GetMapping("/devtask/attach/{taskId}")
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    public void taskAttachment(@PathVariable long taskId, @AuthenticationPrincipal CurrentUser user,
                                HttpServletRequest request, HttpServletResponse response) throws IOException {
        downloads.send(reports.taskAttachment(taskId, user), user, request, response);
    }

    /**
     * 下载软件开发任务指示书或需求列表。
     * @param taskId 任务 ID
     * @param kind 文档类别
     * @param user 当前认证用户
     * @param response Word 附件响应
     * @throws IOException 读取模板或发送文档失败
     */
    @GetMapping("/req/softwareTask/download/{taskId}/{kind}")
    @PreAuthorize("@ss.hasPermi('system:file:list') or @ss.hasPermi('system:file:task:list')")
    public void softwareTask(@PathVariable long taskId, @PathVariable String kind,
                             @AuthenticationPrincipal CurrentUser user, HttpServletResponse response) throws IOException {
        var document = documents.render(taskId, kind, user);
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(document.name(), StandardCharsets.UTF_8).build().toString());
        response.setContentLength(document.content().length);
        response.getOutputStream().write(document.content());
    }
}

