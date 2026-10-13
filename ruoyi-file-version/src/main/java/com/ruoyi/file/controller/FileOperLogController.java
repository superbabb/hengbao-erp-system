package com.ruoyi.file.controller;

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
     * .删除文件操作记录
     */
    @PreAuthorize("@ss.hasPermi('system:file:operlog:remove')")
    @Log(title = "文件操作记录", businessType = BusinessType.DELETE)
    @DeleteMapping("/{operIds}")
    public AjaxResult remove(@PathVariable Long[] operIds)
    {
        return toAjax(fileOperLogService.deleteFileOperLogByOperIds(operIds));
    }

    /**
     * .查询文件操作记录列表
     * <p>
     * 2026-10-13：权限从单一 {@code system:file:operlog:list} 改为**任一即可**。
     * 原因：「逐工序派发」页要把该需求的历史操作展示在时间线上，
     * 而派发人员只有 {@code system:file:assign:staff}，拿不到 {@code operlog:list} → 403。
     * <p>
     * 用 hasAnyPermi 而不是直接替换：
     * {@code operlog:list} 还归 bussiness / tech（项目日志页在用），
     * 他们**没有** assign:staff —— 直接换会让项目日志页反过来 403。
     */
    @PreAuthorize("@ss.hasAnyPermi('system:file:operlog:list,system:file:assign:staff')")
    @GetMapping("/list")
    public TableDataInfo list(FileOperLog fileOperLog)
    {
        startPage();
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
     * .导出文件操作记录列表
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
