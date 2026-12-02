package com.ruoyi.file.controller;

import java.util.Arrays;
import java.util.List;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.file.domain.SysIndModule;
import com.ruoyi.file.service.ISysIndModuleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 工业化模块 Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/indmodule")
public class SysIndModuleController extends BaseController
{
    @Autowired
    private ISysIndModuleService sysIndModuleService;

    /** 模块表的排序列，与前端 indmodule 页表头一致（该 SQL 无表别名） */
    private static final List<String> SORT_COLUMNS = Arrays.asList(
            "module_code", "module_name", "status", "sort_no");

    @PreAuthorize("@ss.hasPermi('system:ind:module:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysIndModule query)
    {
        startPage(SORT_COLUMNS);
        List<SysIndModule> list = sysIndModuleService.selectList(query);
        return getDataTable(list);
    }

    /** 工业化单下单下拉：仅启用状态 */
    @PreAuthorize("@ss.hasPermi('system:ind:module:list')")
    @GetMapping("/options")
    public AjaxResult options()
    {
        return AjaxResult.success(sysIndModuleService.selectOptions());
    }

    @PreAuthorize("@ss.hasPermi('system:ind:module:list')")
    @GetMapping("/{moduleId}")
    public AjaxResult detail(@PathVariable("moduleId") String moduleId)
    {
        SysIndModule m = sysIndModuleService.selectById(moduleId);
        return m == null ? AjaxResult.error("模块不存在") : AjaxResult.success(m);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:module:add')")
    @Log(title = "工业化模块", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody SysIndModule module)
    {
        return sysIndModuleService.insertModule(module);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:module:edit')")
    @Log(title = "工业化模块", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody SysIndModule module)
    {
        return sysIndModuleService.updateModule(module);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:module:remove')")
    @Log(title = "工业化模块", businessType = BusinessType.DELETE)
    @DeleteMapping("/{moduleId}")
    public AjaxResult remove(@PathVariable("moduleId") String moduleId)
    {
        return sysIndModuleService.deleteModule(moduleId);
    }
}
