package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.PageRequest;
import com.hengbao.common.TableDataInfo;
import com.hengbao.file.domain.FileLogRow;
import com.hengbao.file.mapper.FileLogReadMapper;
import com.hengbao.file.mapper.FileOperationMapper;
import com.hengbao.file.service.FileLogExport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

/**
 * 提供文件操作日志的分页查询、单条详情和统计查询。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/operlog")
public class FileLogReadController {
    private static final Set<String> SORT_COLUMNS = Set.of("fol.oper_type", "fol.project_name", "fol.business_type",
            "fol.file_name", "fol.version_number", "fol.file_size", "oper_user_nick_name", "fol.oper_ip", "fol.oper_time");

    private final FileLogReadMapper mapper;
    private final FileOperationMapper operations;
    private final FileLogExport exporter;

    /**
     * 初始化文件日志查询依赖。
     * @param mapper 文件操作日志 Mapper
     * @param operations 文件操作日志写入 Mapper
     * @param exporter 日志导出服务
     */
    public FileLogReadController(FileLogReadMapper mapper, FileOperationMapper operations, FileLogExport exporter) {
        this.mapper = mapper;
        this.operations = operations;
        this.exporter = exporter;
    }

    /**
     * 限定日志查询可绑定的文件、操作人、类型和时间字段。
     * @param binder Spring MVC 请求数据绑定器
     */
    @InitBinder
    void allowFilters(WebDataBinder binder) {
        binder.setAllowedFields("fileId", "versionId", "projectName", "businessType", "fileName", "operType",
                "operUserId", "operUserName", "operIp", "params[beginTime]", "params[endTime]");
    }

    /**
     * 按筛选条件分页查询文件操作日志。
     * @param filter 文件日志筛选条件
     * @param request 携带分页及排序参数的 HTTP 请求
     * @return 文件操作日志分页结果
     */
    @GetMapping("/list")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:list') or @ss.hasPermi('system:file:assign:staff')")
    public TableDataInfo<FileLogRow> list(FileLogRow filter, HttpServletRequest request) {
        return PageRequest.from(request).query(SORT_COLUMNS, () -> mapper.list(filter));
    }

    /**
     * 按操作 ID 查询一条文件操作日志。
     * @param operId 操作日志 ID
     * @return 日志详情响应，记录不存在时无 data 字段
     */
    @GetMapping("/{operId}")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:query')")
    public AjaxResult detail(@PathVariable Long operId) {
        return AjaxResult.success(mapper.detail(operId));
    }

    /**
     * 统计符合筛选条件的文件操作日志。
     * @param filter 文件日志筛选条件
     * @return 包含操作总数和上传、下载次数的响应
     */
    @GetMapping("/stats")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:list')")
    public AjaxResult stats(FileLogRow filter) {
        return AjaxResult.success(mapper.stats(filter));
    }

    /**
     * 导出符合条件的文件业务日志。
     * @param filter 日志查询条件
     * @param response Excel 下载响应
     * @throws IOException 写出文件失败
     */
    @PostMapping("/export")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:export')")
    public void export(FileLogRow filter, HttpServletResponse response) throws IOException {
        exporter.write(filter, response);
    }

    /**
     * 删除指定文件业务日志。
     * @param operIds 操作 ID 列表
     * @return 删除结果
     */
    @DeleteMapping("/{operIds}")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:remove')")
    public AjaxResult remove(@PathVariable List<String> operIds) {
        operations.remove(operIds);
        return AjaxResult.success();
    }

    /**
     * 清空文件业务日志。
     * @return 清理结果
     */
    @DeleteMapping("/clean")
    @PreAuthorize("@ss.hasPermi('system:file:operlog:remove')")
    public AjaxResult clean() {
        operations.clean();
        return AjaxResult.success();
    }
}
