package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.DevTaskDispatchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 接收工序派发及补派请求。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/devtask")
@RequiredArgsConstructor
public class DevTaskDispatchController {
    private final DevTaskDispatchService service;

    /**
     * 派发开发任务工序。
     * @param input 派发单
     * @param user 当前认证用户
     * @return 操作结果和任务编号
     */
    @PostMapping("/dispatch")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult dispatch(@Valid @RequestBody DevTaskDispatchService.Input input,
                               @AuthenticationPrincipal CurrentUser user) {
        var task = service.dispatch(input, user);
        return AjaxResult.success().with("msg", "已派发").with("taskNo", task.getTaskNo()).with("taskId", task.getTaskId().toString());
    }
}

