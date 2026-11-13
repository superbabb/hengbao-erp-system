package com.ruoyi.file.controller;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.service.ISysIndParamService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 工业化参数总表 Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/indparam")
public class SysIndParamController extends BaseController
{
    @Autowired
    private ISysIndParamService sysIndParamService;

    /** 参数总表的排序列，与前端 indparam 页表头一致（该 SQL 无表别名） */
    private static final List<String> SORT_COLUMNS = Arrays.asList(
            "industrial_code", "customer_name", "chip_model", "data_type",
            "req_file_name", "spec_name", "project_type");

    /** 分页列表 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysIndParam query)
    {
        startPage(SORT_COLUMNS);
        List<SysIndParam> list = sysIndParamService.selectList(query);
        return getDataTable(list);
    }

    /** 统计：待补号行数，供列表页顶部展示 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/stats")
    public AjaxResult stats()
    {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("blankCode", sysIndParamService.countBlank());
        return AjaxResult.success(data);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/{paramId}")
    public AjaxResult detail(@PathVariable("paramId") String paramId)
    {
        SysIndParam p = sysIndParamService.selectById(paramId);
        return p == null ? AjaxResult.error("参数不存在") : AjaxResult.success(p);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/logs/{paramId}")
    public AjaxResult logs(@PathVariable("paramId") String paramId)
    {
        return AjaxResult.success(sysIndParamService.selectLogs(paramId));
    }

    /** 导入预览：只解析不落库 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:import')")
    @PostMapping("/import/preview")
    public AjaxResult preview(@RequestParam("file") MultipartFile file)
    {
        return AjaxResult.success(sysIndParamService.previewImport(file));
    }

    /** 执行导入 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:import')")
    @Log(title = "工业化参数导入", businessType = BusinessType.IMPORT)
    @PostMapping("/import")
    public AjaxResult doImport(@RequestParam("file") MultipartFile file)
    {
        return sysIndParamService.doImport(file);
    }

    /** 编辑单行 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:edit')")
    @Log(title = "工业化参数", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody SysIndParam param)
    {
        return sysIndParamService.updateParam(param);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:param:edit')")
    @Log(title = "工业化参数", businessType = BusinessType.DELETE)
    @DeleteMapping("/{paramId}")
    public AjaxResult remove(@PathVariable("paramId") String paramId)
    {
        return sysIndParamService.deleteParam(paramId);
    }
}
