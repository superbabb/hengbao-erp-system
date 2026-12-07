package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.mapper.FileCatalogMapper;
import com.hengbao.file.service.FileCatalog;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 提供文件夹、历史版本、同系列预检及归档候选查询。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file")
public class FileCatalogController {
    private final FileCatalog catalog;
    private final FileCatalogMapper mapper;

    /**
     * 初始化文件目录查询依赖。
     * @param catalog 文件目录服务
     * @param mapper 文件目录 Mapper
     */
    public FileCatalogController(FileCatalog catalog, FileCatalogMapper mapper) {
        this.catalog = catalog;
        this.mapper = mapper;
    }

    /**
     * 查询可用于目录树的全部有效文件夹。
     * @return 文件夹列表
     */
    @GetMapping("/dirTree")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult directories() {
        return AjaxResult.success(catalog.directories());
    }

    /**
     * 查询指定文件的版本列表和版本标签。
     * @param fileId 文件 ID
     * @return 版本数据
     */
    @GetMapping("/version/list/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:version:list')")
    public AjaxResult versions(@PathVariable String fileId) {
        return AjaxResult.success(catalog.versions(fileId));
    }

    /**
     * 预检文件名的系列与版本重复情况。
     * @param fileName 待提交文件名
     * @param user 当前认证用户
     * @return 含 duplicated 和 series 的预检结果
     */
    @GetMapping("/req/seriesCheck")
    @PreAuthorize("@ss.hasPermi('system:file:req:submit')")
    public AjaxResult series(@RequestParam(required = false) String fileName, @AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(catalog.series(fileName, user.account().getUserName()));
    }

    /**
     * 查询归档摘要和下一个版本展示值。
     * @param fileId 需求 ID
     * @return 归档摘要
     */
    @GetMapping("/archiveInfo")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult archiveInfo(@RequestParam String fileId) {
        return AjaxResult.success(catalog.archiveInfo(fileId));
    }

    /**
     * 查询目标目录内的并入候选。
     * @param parentId 目标目录 ID
     * @return 候选需求列表
     */
    @GetMapping("/req/mergeTargets/{parentId}")
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult mergeTargets(@PathVariable String parentId) {
        return AjaxResult.success(mapper.mergeTargets(parentId));
    }

    /**
     * 查找同系列归档需求。
     * @param fileId 待归档需求 ID
     * @return 匹配和合并可用性信息
     */
    @GetMapping("/req/matchByName/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:check:audit')")
    public AjaxResult archiveMatch(@PathVariable String fileId) {
        return AjaxResult.success(catalog.archiveMatch(fileId));
    }

    /**
     * 按文件名或需求编号搜索归档替换候选。
     * @param keyword 可选的搜索词
     * @return 匹配的归档需求
     */
    @GetMapping("/replaceCandidates")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult replaceCandidates(@RequestParam(defaultValue = "") String keyword) {
        String search = keyword.trim();
        return AjaxResult.success(mapper.replaceCandidates(search, search.isEmpty() ? 20 : 35));
    }
}
