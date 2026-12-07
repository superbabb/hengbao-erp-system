package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.DevProcessService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 接收开发工序提交、验收和改派请求。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
@RequiredArgsConstructor
public class DevProcessController {
    private final DevProcessService service;

    /**
     * 提交工序及可选附件。
     * @param processId   工序 ID
     * @param remark      开发说明
     * @param packageName 工业化包名
     * @param file        工序附件
     * @param user        当前认证用户
     * @param request     请求信息
     * @return 提交结果
     */
    @PostMapping("/req/process/complete")
    @PreAuthorize("@ss.hasPermi('system:file:dev:finish')")
    public AjaxResult complete(@RequestParam String processId, @RequestParam(required = false) String remark,
                               @RequestParam(required = false) String packageName, @RequestParam(required = false) MultipartFile file,
                               @AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        return AjaxResult.success().with("msg", service.complete(processId, file, remark, packageName, user, request.getRemoteAddr()));
    }

    /**
     * 验收或退回工序。
     * @param input   验收请求
     * @param user    当前认证用户
     * @param request 请求信息
     * @return 验收结果
     */
    @PostMapping("/req/process/verify")
    @PreAuthorize("@ss.hasPermi('system:file:dev:verify')")
    public AjaxResult verify(@Valid @RequestBody Verification input, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        service.verify(input.processId(), input.pass(), input.remark(), user, request.getRemoteAddr());
        return AjaxResult.success().with("msg", input.pass() ? "已通过" : "已退回");
    }

    /**
     * 为未提交工序更换开发人员。
     * @param input 工序和新人员
     * @param user  当前认证用户
     * @return 改派结果
     */
    @PostMapping("/devtask/reassignProcess")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult reassign(@Valid @RequestBody Reassignment input, @AuthenticationPrincipal CurrentUser user) {
        service.reassign(input.processId(), input.devUserId(), user);
        return AjaxResult.success().with("msg", "已改派");
    }

    /**
     * 工序验收请求。
     * @author pigzhu
     */
    public record Verification(@NotBlank String processId, @NotNull Boolean pass, String remark) {
    }

    /**
     * 摘要内容
     * @author pigzhu
     */
    public record Reassignment(@NotBlank String processId, @NotNull Long devUserId) {
    }

}

