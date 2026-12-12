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
            "industrial_code", "chip_model", "data_type", "req_file_name", "spec_name");

    /** 待重启页可排序列：比参数表多一个休眠时间 */
    private static final List<String> SLEEP_SORT_COLUMNS = Arrays.asList(
            "industrial_code", "chip_model", "data_type", "req_file_name", "spec_name", "sleep_time");

    /** 分页列表 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysIndParam query)
    {
        startPage(SORT_COLUMNS);
        List<SysIndParam> list = sysIndParamService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/{paramId}")
    public AjaxResult detail(@PathVariable("paramId") String paramId)
    {
        SysIndParam p = sysIndParamService.selectById(paramId);
        return p == null ? AjaxResult.error("参数不存在") : AjaxResult.success(p);
    }

    /** 工业化单详情：基本信息 + 已派工序 + 检查表附件 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/{paramId}/detail")
    public AjaxResult detailWithProcesses(@PathVariable("paramId") String paramId)
    {
        Map<String, Object> d = sysIndParamService.selectDetailWithProcesses(paramId);
        return d == null ? AjaxResult.error("参数不存在") : AjaxResult.success(d);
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

    /** 建工业化单：需求表 + 模块 + 数据类型 + 单号 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:add')")
    @Log(title = "工业化单", businessType = BusinessType.INSERT)
    @PostMapping("/create")
    public AjaxResult create(@RequestBody SysIndParam param)
    {
        return sysIndParamService.createOrder(param);
    }

    /** 待重启列表：只返回 status=1 的单 */
    @PreAuthorize("@ss.hasPermi('system:ind:sleep')")
    @GetMapping("/sleeping")
    public TableDataInfo sleeping(SysIndParam query)
    {
        startPage(SLEEP_SORT_COLUMNS);
        return getDataTable(sysIndParamService.selectSleeping(query));
    }

    /** 派发页查当前单：按派发记录 + 需求表定位 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/byAssign")
    public AjaxResult byAssign(String assignId, String fileId)
    {
        SysIndParam p = sysIndParamService.selectByAssign(assignId, fileId);
        return p == null ? AjaxResult.success() : AjaxResult.success(p);
    }

    /** 某需求表某版本上挂的单；无单时 data 为空 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/byVersion")
    public AjaxResult byVersion(String fileId, String versionId)
    {
        SysIndParam p = sysIndParamService.selectByVersion(fileId, versionId);
        return p == null ? AjaxResult.success() : AjaxResult.success(p);
    }

    /** 某需求组合上挂的单；无单时 data 为空 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/byCombo")
    public AjaxResult byCombo(String comboId)
    {
        SysIndParam p = sysIndParamService.selectByCombo(comboId);
        return p == null ? AjaxResult.success() : AjaxResult.success(p);
    }

    /** 未绑版本的历史单：手动挂单下拉 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/unbound")
    public AjaxResult unbound(String keyword)
    {
        return AjaxResult.success(sysIndParamService.selectUnbound(keyword));
    }

    /** 未结束的工业化单：待分派页工业化组列表 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/unfinished")
    public AjaxResult unfinished()
    {
        return AjaxResult.success(sysIndParamService.selectUnfinishedOrders());
    }

    /** 按模块与数据类型生成建议单号；模块缺编码时 data 为 null */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/suggestCode")
    public AjaxResult suggestCode(String chipModel, String dataType)
    {
        /*
         * 必须走两参重载：success(String) 会把单号当成提示语放进 msg，
         * data 留空，前端读 res.data 拿不到。
         */
        return AjaxResult.success("操作成功", sysIndParamService.suggestCode(chipModel, dataType));
    }

    /** 已绑版本、未休眠的单：待派发页选单下拉。传 fileId 时只返回该需求表下的单 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/bound")
    public AjaxResult bound(String keyword, String fileId)
    {
        return AjaxResult.success(sysIndParamService.selectBound(keyword, fileId));
    }

    /** 该版本在工业化组的组级派发记录；无记录时 data 为空 */
    @PreAuthorize("@ss.hasPermi('system:ind:param:list')")
    @GetMapping("/groupAssign")
    public AjaxResult groupAssign(String fileId, String versionId)
    {
        java.util.Map<String, Object> m = sysIndParamService.findGroupAssign(fileId, versionId);
        return m == null ? AjaxResult.success() : AjaxResult.success(m);
    }

    /** 手动挂单：历史单绑到需求表版本，并可一并挂上已有任务 */
    @PreAuthorize("@ss.hasPermi('system:ind:sleep')")
    @Log(title = "工业化单挂单", businessType = BusinessType.UPDATE)
    @PostMapping("/{paramId}/bind")
    public AjaxResult bind(@PathVariable("paramId") String paramId,
                           @RequestBody java.util.Map<String, Object> body)
    {
        String fileId = body.get("fileId") == null ? null : String.valueOf(body.get("fileId"));
        String versionId = body.get("versionId") == null ? null : String.valueOf(body.get("versionId"));
        java.util.List<Long> taskIds = new java.util.ArrayList<>();
        Object raw = body.get("taskIds");
        if (raw instanceof java.util.List)
        {
            for (Object o : (java.util.List<?>) raw)
            {
                if (o != null)
                {
                    try
                    {
                        taskIds.add(Long.valueOf(String.valueOf(o)));
                    }
                    catch (NumberFormatException ignored)
                    {
                    }
                }
            }
        }
        return sysIndParamService.bindOrder(paramId, fileId, versionId, taskIds);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:sleep')")
    @Log(title = "工业化单休眠", businessType = BusinessType.UPDATE)
    @PostMapping("/{paramId}/sleep")
    public AjaxResult sleep(@PathVariable("paramId") String paramId)
    {
        return sysIndParamService.sleepOrder(paramId);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:sleep')")
    @Log(title = "工业化单重启", businessType = BusinessType.UPDATE)
    @PostMapping("/{paramId}/wake")
    public AjaxResult wake(@PathVariable("paramId") String paramId)
    {
        return sysIndParamService.wakeOrder(paramId);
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
