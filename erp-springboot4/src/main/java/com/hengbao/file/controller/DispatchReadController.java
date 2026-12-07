package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DispatchOverview;
import com.hengbao.file.mapper.DispatchReadMapper;
import com.hengbao.file.service.DispatchReadService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供需求派发概览和分组明细接口，按权限控制人员级明细。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/dispatch-overview")
@PreAuthorize("@ss.hasPermi('system:file:dispatch:list')")
public class DispatchReadController {
    private static final Set<String> SORT_COLUMNS = Set.of("sf.req_code", "sf.project_name", "sf.audit_status");
    private final DispatchReadMapper mapper;
    private final DispatchReadService dispatch;

    /**
     * 初始化派发总览查询依赖。
     * @param mapper 派发总览查询 Mapper
     * @param dispatch 派发明细服务
     */
    public DispatchReadController(DispatchReadMapper mapper, DispatchReadService dispatch) {
        this.mapper = mapper;
        this.dispatch = dispatch;
    }

    /**
     * 按需求表名称查询派发总览。
     * @param fileName 可选的需求表名称筛选值
     * @param request 携带分页及排序参数的 HTTP 请求
     * @return 派发总览分页结果
     */
    @GetMapping("/list")
    public TableDataInfo<DispatchOverview> list(@RequestParam(required = false) String fileName,
                                                HttpServletRequest request) {
        return PageRequest.from(request).query(SORT_COLUMNS, () -> mapper.list(fileName));
    }

    /**
     * 查询指定需求的派发明细，有相应权限时附带人员派发。
     * @param fileId 需求表 ID
     * @param includeStaff 是否请求人员级派发明细
     * @param user 当前认证用户
     * @return 包含派发明细的响应
     */
    @GetMapping("/lines")
    public AjaxResult lines(@RequestParam String fileId, @RequestParam(defaultValue = "false") boolean includeStaff,
                            @AuthenticationPrincipal CurrentUser user) {
        boolean canReadStaff = includeStaff && user.hasPermission("system:file:list")
                && user.hasPermission("system:file:assign:staff");
        return AjaxResult.success(dispatch.lines(fileId, canReadStaff));
    }
}
