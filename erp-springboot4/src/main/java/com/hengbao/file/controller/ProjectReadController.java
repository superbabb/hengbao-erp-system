package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.file.domain.ProjectOverview;
import com.hengbao.file.mapper.ProjectReadMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

/**
 * 提供项目概览、项目关联需求和汇总状态的查询接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/project")
public class ProjectReadController {
    private static final Set<String> SORT_COLUMNS = Set.of("p.project_id", "p.project_name", "p.del_flag",
            "p.create_by", "p.create_time", "p.update_by", "p.update_time", "p.remark",
            "project_id", "project_name", "del_flag", "create_by", "create_time", "update_by", "update_time", "remark",
            "file_count", "done_count", "unknown_count", "project_status", "task_count");

    private final ProjectReadMapper mapper;

    /**
     * 初始化项目查询依赖。
     * @param mapper 项目查询 Mapper
     */
    public ProjectReadController(ProjectReadMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 按项目名称查询项目概览。
     * @param projectName 可选的项目名称筛选值
     * @param request 携带分页及排序参数的 HTTP 请求
     * @return 项目概览分页结果
     */
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:project:list')")
    public TableDataInfo<ProjectOverview> list(@RequestParam(required = false) String projectName,
                                                HttpServletRequest request) {
        String name = projectName == null ? null : projectName.trim();
        return PageRequest.from(request).query(SORT_COLUMNS, () -> mapper.list(name));
    }

    /**
     * 搜索可用于系统线派发的项目。
     * @param keyword 可选项目名称
     * @return 项目及最近任务资料
     */
    @GetMapping("/search")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult search(@RequestParam(required = false) String keyword) {
        return AjaxResult.success(mapper.search(keyword == null ? "" : keyword.trim()));
    }

    /**
     * 查询项目关联需求并标出其在指定组的派发情况。
     * @param projectId 项目 ID
     * @param groupCode 用于判断是否已派发的组编码，可省略
     * @return 关联需求列表响应，项目 ID 为空时返回空列表
     */
    @GetMapping("/files")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult files(@RequestParam String projectId, @RequestParam(required = false) String groupCode) {
        return AjaxResult.success(StringUtils.hasLength(projectId) ? mapper.files(projectId, groupCode) : List.of());
    }

    /**
     * 查询项目的需求数量和汇总状态。
     * @param projectId 项目 ID
     * @return 项目进度响应，项目 ID 为空时无 data 字段
     */
    @GetMapping("/status")
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    public AjaxResult status(@RequestParam String projectId) {
        return AjaxResult.success(StringUtils.hasLength(projectId) ? mapper.status(projectId) : null);
    }
}
