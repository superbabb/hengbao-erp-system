package com.ruoyi.file.controller;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;
import com.ruoyi.file.service.ISysProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 项目 Controller，供派发页面选项目与项目列表使用。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/project")
public class SysProjectController extends BaseController
{
    @Autowired
    private ISysProjectService sysProjectService;

    /**
     * 项目列表（系统管理 → 项目管理）。分页 + 按项目名模糊检索，每项带需求表数、任务数与派生项目状态。
     */
    @PreAuthorize("@ss.hasPermi('system:project:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysProject project)
    {
        startPage();
        List<SysProjectVo> list = sysProjectService.list(project);
        return getDataTable(list);
    }

    /**
     * 模糊检索已有项目，返回带旁证的候选（已挂需求表数 / 最近派发时间）。
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/search")
    public AjaxResult search(@RequestParam(value = "keyword", required = false) String keyword)
    {
        return AjaxResult.success(sysProjectService.search(keyword));
    }

    /**
     * 项目下的需求表清单，每项带 {@code dispatched} 标记（本组是否已有任务）。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码（系统线固定 system）
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/files")
    public AjaxResult files(@RequestParam("projectId") String projectId,
                            @RequestParam(value = "groupCode", required = false) String groupCode)
    {
        return AjaxResult.success(sysProjectService.filesOf(projectId, groupCode));
    }

    /**
     * 项目状态聚合，返回 {@code {projectStatus, fileCount, doneCount}}；状态按需求表派生，不存状态列。
     *
     * @param projectId 项目ID
     */
    @PreAuthorize("@ss.hasPermi('system:file:assign:staff')")
    @GetMapping("/status")
    public AjaxResult status(@RequestParam("projectId") String projectId)
    {
        return AjaxResult.success(sysProjectService.statusOf(projectId));
    }
}
