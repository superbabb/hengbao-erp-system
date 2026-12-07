package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.GroupDispatchService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供需求到组、组合到组和关闭待派发接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
public class GroupDispatchController {
    private final GroupDispatchService service;

    /**
     * 初始化派发接口依赖。
     * @param service 组派发服务
     */
    public GroupDispatchController(GroupDispatchService service) {
        this.service = service;
    }

    /**
     * 将需求派到所选业务组。
     * @param input 需求及派发去向
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 派发结果
     */
    @PostMapping("/req/assignGroup")
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult assign(@Valid @RequestBody DispatchInput input, @AuthenticationPrincipal CurrentUser user,
                             HttpServletRequest request) {
        service.assign(input.fileId(), input.groupCodes(), input.remark(), input.requirementList(), user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 关闭未开始办理的组派发。
     * @param input 要关闭的派发及原因
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 关闭结果
     */
    @PostMapping("/req/assign/close")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff') or @ss.hasPermi('system:file:assign:team')")
    public AjaxResult close(@Valid @RequestBody CloseInput input, @AuthenticationPrincipal CurrentUser user,
                            HttpServletRequest request) {
        service.close(input.assignId(), input.remark(), user, request.getRemoteAddr());
        return AjaxResult.success();
    }

    /**
     * 将组合及其需求派到所选组。
     * @param input 组合及派发去向
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 组合派发结果
     */
    @PostMapping("/combo/assignWithGroups")
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    public AjaxResult assignCombo(@Valid @RequestBody ComboInput input, @AuthenticationPrincipal CurrentUser user,
                                  HttpServletRequest request) {
        service.assignCombo(input.comboId(), input.groupCodes(), input.remark(), user, request.getRemoteAddr());
        return AjaxResult.success().with("comboId", input.comboId());
    }

    /**
     * 批量向工业化组派发组合，每个组合作为独立事务。
     * @param input 待派发组合列表
     * @param user 当前认证用户
     * @param request HTTP 请求
     * @return 各组合的派发结果及成功数
     */
    @PostMapping("/combo/assignBatch")
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    public AjaxResult assignBatch(@Valid @RequestBody ComboBatchInput input, @AuthenticationPrincipal CurrentUser user,
                                  HttpServletRequest request) {
        List<Map<String, Object>> results = new ArrayList<>();
        int success = 0;
        for (String id : input.comboIds().stream().distinct().toList()) {
            try {
                service.assignCombo(id, List.of("industrial"), input.remark(), user, request.getRemoteAddr());
                results.add(Map.of("comboId", id, "success", true, "ok", true, "msg", "已派发"));
                success++;
            } catch (ServiceException exception) {
                results.add(Map.of("comboId", id, "success", false, "ok", false, "msg", exception.getMessage()));
            }
        }
        return AjaxResult.success(Map.of("total", results.size(), "successCount", success, "results", results));
    }

    /**
     * 单需求的组派发参数。
     * @author pigzhu
     */
    public record DispatchInput(@NotBlank String fileId, @NotEmpty List<@NotBlank String> groupCodes,
                                String remark, List<String> requirementList) {}

    /**
     * 关闭组派发的表单。
     * @author pigzhu
     */
    public record CloseInput(@NotBlank String assignId, String remark) {}

    /**
     * 单组合的派发参数。
     * @author pigzhu
     */
    public record ComboInput(@NotBlank String comboId, @NotEmpty List<@NotBlank String> groupCodes,
                             String remark) {}

    /**
     * 组合批量派发参数。
     * @author pigzhu
     */
    public record ComboBatchInput(@NotEmpty List<@NotBlank String> comboIds, String remark) {}
}
