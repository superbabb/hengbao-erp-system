package com.ruoyi.file.controller;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.file.domain.vo.DispatchOverviewVo;
import com.ruoyi.file.service.IFileDispatchOverviewService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * 「所有派发」查询 Controller，系统管理 → 所有派发。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/dispatch-overview")
public class FileDispatchOverviewController extends BaseController
{
    @Autowired
    private IFileDispatchOverviewService dispatchOverviewService;

    /** 已派发概览的排序列，与前端 dispatchoverview 页表头一致；派发数量 / 派发时间是派生表达式，不支持排序 */
    private static final List<String> SORT_COLUMNS =
            Arrays.asList("sf.req_code", "sf.project_name", "sf.audit_status");

    /**
     * 有派发记录的需求表清单，按需求名称模糊检索。
     */
    @PreAuthorize("@ss.hasPermi('system:file:dispatch:list')")
    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(value = "fileName", required = false) String fileName)
    {
        startPage(SORT_COLUMNS);
        List<DispatchOverviewVo> list = dispatchOverviewService.listFiles(fileName);
        return getDataTable(list);
    }

    /**
     * 某需求下的组级派发明细，展开行按需拉取。
     */
    @PreAuthorize("@ss.hasPermi('system:file:dispatch:list')")
    @GetMapping("/lines")
    public AjaxResult lines(@RequestParam("fileId") String fileId)
    {
        return AjaxResult.success(dispatchOverviewService.linesOf(fileId));
    }
}
