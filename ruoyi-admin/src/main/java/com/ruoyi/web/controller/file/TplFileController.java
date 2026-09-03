package com.ruoyi.web.controller.file;

import java.util.List;
import javax.servlet.http.HttpServletResponse;

import com.ruoyi.system.service.ITplFileTagService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUtils;
import com.ruoyi.system.domain.TplFile;
import com.ruoyi.system.service.ITplFileService;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;

/**
 * 模板文件Controller
 * 
 * @author ruoyi
 * @date 2026-08-27
 */
@RestController
@RequestMapping("/templete/file")
public class TplFileController extends BaseController
{
    @Autowired
    private ITplFileService tplFileService;

    @Autowired
    private ITplFileTagService tplFileTagService;

    /**
     * 查询模板文件列表
     */
    @PreAuthorize("@ss.hasPermi('templete:file:list')")
    @GetMapping("/list")
    public TableDataInfo list(TplFile tplFile)
    {
        startPage();
        List<TplFile> list = tplFileService.selectTplFileList(tplFile);
        return getDataTable(list);
    }

    /**
     * 导出模板文件列表
     */
    @PreAuthorize("@ss.hasPermi('templete:file:export')")
    @Log(title = "模板文件", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TplFile tplFile)
    {
        List<TplFile> list = tplFileService.selectTplFileList(tplFile);
        ExcelUtil<TplFile> util = new ExcelUtil<TplFile>(TplFile.class);
        util.exportExcel(response, list, "模板文件数据");
    }

    /**
     * 获取模板文件详细信息
     */
    @PreAuthorize("@ss.hasPermi('templete:file:query')")
    @GetMapping(value = "/{fId}")
    public AjaxResult getInfo(@PathVariable("fId") Long fId)
    {
        return success(tplFileService.selectTplFileByFId(fId));
    }

    /**
     * 下载模板文件
     */
    @PreAuthorize("@ss.hasPermi('templete:file:query')")
    @GetMapping("/download/{fId}")
    public void download(@PathVariable("fId") Long fId, HttpServletResponse response)
    {
        try
        {
            TplFile tplFile = tplFileService.selectTplFileByFId(fId);
            if (tplFile == null || StringUtils.isEmpty(tplFile.getFilePath()))
            {
                response.setContentType("application/json;charset=utf-8");
                response.getWriter().write("{\"code\":500,\"msg\":\"文件不存在\",\"data\":null}");
                return;
            }
            FileUtils.setAttachmentResponseHeader(response, tplFile.getfName());
            FileUtils.writeBytes(tplFile.getFilePath(), response.getOutputStream());
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    /**
     * 新增模板文件
     */
    @PreAuthorize("@ss.hasPermi('templete:file:add')")
    @Log(title = "模板文件", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(MultipartFile file, TplFile tplFile)
    {
        // 校验 tagId 是否真的存在
        if (tplFile.getTagId() == null || tplFileTagService.selectTplFileTagByTagId(tplFile.getTagId()) == null) {
            return error("请选择正确的文件类型！");
        }
        if (file == null || file.isEmpty()) {
            return error("请选择要上传的文件！");
        }

        return toAjax(tplFileService.insertTplFile(file, tplFile));
    }

    /**
     * 修改模板文件
     */
    @PreAuthorize("@ss.hasPermi('templete:file:edit')")
    @Log(title = "模板文件", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(MultipartFile file, TplFile tplFile)
    {
        return toAjax(tplFileService.updateTplFile(file, tplFile));
    }

    /**
     * 删除模板文件
     */
    @PreAuthorize("@ss.hasPermi('templete:file:remove')")
    @Log(title = "模板文件", businessType = BusinessType.DELETE)
	@DeleteMapping("/{fIds}")
    public AjaxResult remove(@PathVariable Long[] fIds)
    {
        return toAjax(tplFileService.deleteTplFileByFIds(fIds));
    }
}
