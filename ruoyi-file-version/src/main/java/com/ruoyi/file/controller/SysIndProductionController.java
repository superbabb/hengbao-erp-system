package com.ruoyi.file.controller;

import java.util.List;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.file.domain.SysIndProduction;
import com.ruoyi.file.service.ISysIndProductionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 工业化生产单 Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/indprod")
public class SysIndProductionController extends BaseController
{
    @Autowired
    private ISysIndProductionService sysIndProductionService;

    /** 生产单列表 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysIndProduction query)
    {
        startPage();
        List<SysIndProduction> list = sysIndProductionService.selectList(query);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:list')")
    @GetMapping("/{productionId}")
    public AjaxResult detail(@PathVariable("productionId") String productionId)
    {
        SysIndProduction p = sysIndProductionService.selectDetail(productionId);
        return p == null ? AjaxResult.error("生产单不存在") : AjaxResult.success(p);
    }

    /** 建单参考：该需求表历史上用过的芯片型号与数据类型 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:list')")
    @GetMapping("/options/{fileId}")
    public AjaxResult createOptions(@PathVariable("fileId") String fileId)
    {
        return AjaxResult.success(sysIndProductionService.selectCreateOptions(fileId));
    }

    /** 按任务查生产单：任务详情页的休眠入口用 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:list')")
    @GetMapping("/byTask/{taskId}")
    public AjaxResult byTask(@PathVariable("taskId") Long taskId)
    {
        SysIndProduction p = sysIndProductionService.selectByTaskId(taskId);
        return p == null ? AjaxResult.success() : AjaxResult.success(p);
    }

    /** 某需求表下的生产单 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:list')")
    @GetMapping("/byFile/{fileId}")
    public AjaxResult byFile(@PathVariable("fileId") String fileId)
    {
        return AjaxResult.success(sysIndProductionService.selectByFileId(fileId));
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:add')")
    @Log(title = "工业化生产单", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult create(@RequestBody SysIndProduction production)
    {
        return sysIndProductionService.create(production);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:edit')")
    @Log(title = "工业化生产单", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult update(@RequestBody SysIndProduction production)
    {
        return sysIndProductionService.update(production);
    }

    /** 按生产单派工序 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:edit')")
    @Log(title = "工业化生产单派发", businessType = BusinessType.UPDATE)
    @PostMapping("/dispatch/{productionId}")
    public AjaxResult dispatch(@PathVariable("productionId") String productionId,
                               @RequestBody java.util.Map<String, Object> body)
    {
        @SuppressWarnings("unchecked")
        List<java.util.Map<String, Object>> items =
                (List<java.util.Map<String, Object>>) body.get("items");
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return sysIndProductionService.dispatch(productionId, items, remark);
    }

    /* ==================== 休眠管理 ==================== */

    /** 休眠管理页：只列已休眠的，按三要素查 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:sleep')")
    @GetMapping("/sleeping")
    public TableDataInfo sleeping(@RequestParam(value = "reqKey", required = false) String reqKey,
                                  @RequestParam(value = "chipModel", required = false) String chipModel,
                                  @RequestParam(value = "dataType", required = false) String dataType)
    {
        startPage();
        List<SysIndProduction> list = sysIndProductionService.selectSleeping(reqKey, chipModel, dataType);
        return getDataTable(list);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:sleep')")
    @Log(title = "工业化生产单休眠", businessType = BusinessType.UPDATE)
    @PutMapping("/sleep/{productionId}")
    public AjaxResult sleep(@PathVariable("productionId") String productionId,
                            @RequestParam(value = "reason", required = false) String reason)
    {
        return sysIndProductionService.sleep(productionId, reason);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:sleep')")
    @Log(title = "工业化生产单重启", businessType = BusinessType.UPDATE)
    @PutMapping("/resume/{productionId}")
    public AjaxResult resume(@PathVariable("productionId") String productionId)
    {
        return sysIndProductionService.resume(productionId);
    }

    /* ==================== 其他 ==================== */

    /** 组包输出后记录包名 */
    @PreAuthorize("@ss.hasPermi('system:ind:prod:edit')")
    @PutMapping("/package/{productionId}")
    public AjaxResult savePackage(@PathVariable("productionId") String productionId,
                                  @RequestParam("packageName") String packageName)
    {
        return sysIndProductionService.savePackageName(productionId, packageName);
    }

    @PreAuthorize("@ss.hasPermi('system:ind:prod:remove')")
    @Log(title = "工业化生产单", businessType = BusinessType.DELETE)
    @DeleteMapping("/{productionId}")
    public AjaxResult remove(@PathVariable("productionId") String productionId)
    {
        return sysIndProductionService.delete(productionId);
    }
}
