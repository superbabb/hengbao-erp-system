package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.DevTaskChanges;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供任务编辑、人员改派、返工和终止入口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
@RequiredArgsConstructor
public class DevTaskChangeController {
    private static final String MANAGE = "@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')";
    private final DevTaskChanges changes;

    /**
     * 保存任务编辑。
     * @param input 编辑请求
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 编辑结果
     */
    @PostMapping("/devtask/updateInfo")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult edit(@Valid @RequestBody DevTaskChanges.Edit input, @AuthenticationPrincipal CurrentUser user,
                           HttpServletRequest request) {
        changes.edit(input, user, request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已保存");
    }

    /**
     * 删除旧工业化任务以便重派。
     * @param input 需求及支线
     * @param user 当前认证用户
     * @return 重派准备结果
     */
    @PostMapping("/devtask/deleteAndRedispatch")
    @PreAuthorize("@ss.hasPermi('system:dev:task:assign')")
    public AjaxResult redispatch(@Valid @RequestBody Redispatch input, @AuthenticationPrincipal CurrentUser user) {
        changes.deleteAndRedispatch(input.fileId(), input.lineType(), user);
        return AjaxResult.success().with("msg", "可重新派发");
    }

    /**
     * 改派人员级支线的待办工序。
     * @param input 派发及新人员
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 改派结果
     */
    @PostMapping("/req/assign/reassign")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult reassign(@Valid @RequestBody Reassignment input, @AuthenticationPrincipal CurrentUser user,
                               HttpServletRequest request) {
        changes.reassign(input.assignId(), input.newDevUserId(), input.remark(), user, request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已改派");
    }

    /**
     * 从选定工序重新开启旧人员级支线。
     * @param input 人员级派发和返工点
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 返工结果
     */
    @PostMapping("/req/assign/rework")
    @PreAuthorize(MANAGE)
    public AjaxResult reworkLine(@Valid @RequestBody LineRework input, @AuthenticationPrincipal CurrentUser user,
                                 HttpServletRequest request) {
        changes.reworkLine(input.assignId(), input.fromProcessId(), input.newDevUserId(), input.remark(), user,
                request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已返工");
    }

    /**
     * 从指定工序重开已结单任务。
     * @param input 任务及返工点
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 返工结果
     */
    @PostMapping("/req/assign/reworkTask")
    @PreAuthorize(MANAGE)
    public AjaxResult reworkTask(@Valid @RequestBody TaskRework input, @AuthenticationPrincipal CurrentUser user,
                                 HttpServletRequest request) {
        changes.reworkTask(input.taskId(), input.fromProcessCode(), input.newDevUserId(), input.remark(), false, user,
                request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已返工");
    }

    /**
     * 从已完成的工业化工序发起返工。
     * @param input 任务及工序
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 返工结果
     */
    @PostMapping("/req/assign/reworkProcess")
    @PreAuthorize(MANAGE)
    public AjaxResult reworkProcess(@Valid @RequestBody ProcessRework input, @AuthenticationPrincipal CurrentUser user,
                                    HttpServletRequest request) {
        changes.reworkTask(input.taskId(), input.processCode(), input.newDevUserId(), input.remark(), true, user,
                request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已返工");
    }

    /**
     * 终止派发或开发任务支线。
     * @param input 派发标识和终止说明
     * @param user 当前认证用户
     * @param request 请求信息
     * @return 终止结果
     */
    @PostMapping("/req/assign/terminate")
    @PreAuthorize(MANAGE)
    public AjaxResult terminate(@Valid @RequestBody Termination input, @AuthenticationPrincipal CurrentUser user,
                                HttpServletRequest request) {
        changes.terminate(input.assignId(), input.lineType(), input.remark(), user, request.getRemoteAddr());
        return AjaxResult.success().with("msg", "已终止");
    }

    /**
     * 待重派需求。
     * @author pigzhu
     */
    public record Redispatch(@NotBlank String fileId, @NotBlank String lineType) {}

    /**
     * 人员级派发的改派数据。
     * @author pigzhu
     */
    public record Reassignment(@NotBlank String assignId, @NotNull Long newDevUserId, String remark) {}

    /**
     * 旧人员级支线返工表单。
     * @author pigzhu
     */
    public record LineRework(@NotBlank String assignId, String fromProcessId, Long newDevUserId, String remark) {}

    /**
     * 已结单任务的返工表单。
     * @author pigzhu
     */
    public record TaskRework(@NotNull Long taskId, String fromProcessCode, Long newDevUserId, String remark) {}

    /**
     * 工业化工序返工表单。
     * @author pigzhu
     */
    public record ProcessRework(@NotNull Long taskId, @NotBlank String processCode, Long newDevUserId, String remark) {}

    /**
     * 派发或任务终止表单。
     * @author pigzhu
     */
    public record Termination(@NotBlank String assignId, String lineType, String remark) {}
}

