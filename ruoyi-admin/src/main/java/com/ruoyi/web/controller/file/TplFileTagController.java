package com.ruoyi.web.controller.file;

import java.util.List;
import javax.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.TplFileTag;
import com.ruoyi.system.service.ITplFileTagService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;

/**
 * 模板文件标签Controller
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
@RestController
@RequestMapping("/templete/tag")
public class TplFileTagController extends BaseController
{
    @Autowired
    private ITplFileTagService tplFileTagService;

    /**
     * 查询模板文件标签列表
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:list')")
    @GetMapping("/list")
    public TableDataInfo list(TplFileTag tplFileTag)
    {
        startPage();
        List<TplFileTag> list = tplFileTagService.selectTplFileTagList(tplFileTag);
        return getDataTable(list);
    }

    /**
     * 导出模板文件标签列表
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:export')")
    @Log(title = "模板文件标签", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TplFileTag tplFileTag)
    {
        List<TplFileTag> list = tplFileTagService.selectTplFileTagList(tplFileTag);
        ExcelUtil<TplFileTag> util = new ExcelUtil<TplFileTag>(TplFileTag.class);
        util.exportExcel(response, list, "模板文件标签数据");
    }

    /**
     * 获取模板文件标签详细信息
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:query')")
    @GetMapping(value = "/{tagId}")
    public AjaxResult getInfo(@PathVariable("tagId") Long tagId)
    {
        return success(tplFileTagService.selectTplFileTagByTagId(tagId));
    }

    /**
     * 新增模板文件标签
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:add')")
    @Log(title = "模板文件标签", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody TplFileTag tplFileTag)
    {
        return toAjax(tplFileTagService.insertTplFileTag(tplFileTag));
    }

    /**
     * 修改模板文件标签
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:edit')")
    @Log(title = "模板文件标签", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody TplFileTag tplFileTag)
    {
        return toAjax(tplFileTagService.updateTplFileTag(tplFileTag));
    }

    /**
     * 删除模板文件标签
     */
    @PreAuthorize("@ss.hasPermi('templete:tag:remove')")
    @Log(title = "模板文件标签", businessType = BusinessType.DELETE)
	@DeleteMapping("/{tagIds}")
    public AjaxResult remove(@PathVariable Long[] tagIds)
    {
        return toAjax(tplFileTagService.deleteTplFileTagByTagIds(tagIds));
    }

    /**
     * 获取所有文件标签（用于下拉框）
     */
    @GetMapping("/allList")
    public AjaxResult allList() {
        // 查询所有标签，不进行分页
        TplFileTag queryTag = new TplFileTag();
        List<TplFileTag> list = tplFileTagService.selectTplFileTagList(queryTag);
        return success(list);
    }
}
