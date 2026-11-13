package com.ruoyi.file.controller;

import java.util.Arrays;
import java.util.List;
import javax.servlet.http.HttpServletResponse;

import com.ruoyi.file.service.IFileOperLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.file.domain.FileOperLog;

/**
 * 文件操作记录Controller
 * 
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/operlog")
public class FileOperLogController extends BaseController
{
    @Autowired
    private IFileOperLogService fileOperLogService;

    /**
     * 清空文件操作记录
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:remove')")
    @Log(title = "文件操作记录", businessType = BusinessType.CLEAN)
    @DeleteMapping("/clean")
    public AjaxResult clean()
    {
        return toAjax(fileOperLogService.cleanFileOperLog());
    }

    /**
     * 删除文件操作记录
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:remove')")
    @Log(title = "文件操作记录", businessType = BusinessType.DELETE)
    @DeleteMapping("/{operIds}")
    public AjaxResult remove(@PathVariable Long[] operIds)
    {
        return toAjax(fileOperLogService.deleteFileOperLogByOperIds(operIds));
    }

    /**
     * 查询文件操作记录列表。
     */
    /** 操作日志的排序列，与前端 log 页表头一致 */
    private static final List<String> SORT_COLUMNS = Arrays.asList(
            "fol.oper_type", "fol.project_name", "fol.business_type", "fol.file_name",
            "fol.version_number", "fol.file_size", "oper_user_nick_name",
            "fol.oper_ip", "fol.oper_time");

    @PreAuthorize("@ss.hasAnyPermi('system:file:operlog:list,system:file:assign:staff')")
    @GetMapping("/list")
    public TableDataInfo list(FileOperLog fileOperLog)
    {
        startPage(SORT_COLUMNS);
        List<FileOperLog> list = fileOperLogService.selectFileOperLogList(fileOperLog);
        return getDataTable(list);
    }

    /**
     * 获取文件操作记录详细信息(暂时没用到)
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:query')")
    @GetMapping(value = "/{operId}")
    public AjaxResult getInfo(@PathVariable("operId") Long operId)
    {
        return AjaxResult.success(fileOperLogService.selectFileOperLogByOperId(operId));
    }

    /**
     * 导出文件操作记录列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:export')")
    @Log(title = "文件操作记录", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, FileOperLog fileOperLog)
    {
        List<FileOperLog> list = fileOperLogService.selectFileOperLogList(fileOperLog);
        ExcelUtil<FileOperLog> util = new ExcelUtil<FileOperLog>(FileOperLog.class);
        util.exportExcel(response, list, "文件操作记录数据");
    }

    /**
     * 统计文件操作记录
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:list')")
    @GetMapping("/stats")
    public AjaxResult stats(FileOperLog fileOperLog)
    {
        return AjaxResult.success(fileOperLogService.selectFileOperLogStats(fileOperLog));
    }

}
