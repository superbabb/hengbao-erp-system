package com.hengbao.file.controller;

import com.hengbao.common.TableDataInfo;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.service.FileLibrary;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供文件库目录浏览和搜索接口，并限制可绑定的查询字段。
 * @author pigzhu
 */
@RestController
public class FileLibraryController {
    private final FileLibrary library;

    /**
     * 初始化文件库查询依赖。
     * @param library 文件库服务
     */
    public FileLibraryController(FileLibrary library) {
        this.library = library;
    }

    /**
     * 限定文件库查询可绑定的目录、文件及扩展筛选字段。
     * @param binder Spring MVC 请求数据绑定器
     */
    @InitBinder
    void allowFilters(WebDataBinder binder) {
        binder.setAllowedFields("parentId", "projectId", "projectName", "fileName", "isFolder",
                "currentPath", "createBy", "tags", "tags[*]", "params[parentPath]", "params[hideInvalid]",
                "params[recursive]", "params[beginTime]", "params[endTime]", "params[auditTab]",
                "params[minAuditStatus]", "params[pageNum]", "params[pageSize]");
    }

    /**
     * 查询文件库目录或搜索结果。
     * @param query 目录和文件筛选条件
     * @return 包含文件及目录行的列表响应
     */
    @GetMapping("/system/file/list")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public TableDataInfo<FileRow> list(FileRow query) {
        return TableDataInfo.from(library.list(query));
    }
}
