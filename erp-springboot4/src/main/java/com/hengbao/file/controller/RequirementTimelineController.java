package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.file.domain.FileLogRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.mapper.DispatchReadMapper;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileLogReadMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.mapper.RequirementCheckMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 汇总需求时间线的审核、上传、版本和派发记录。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/req")
public class RequirementTimelineController {
    private static final Set<String> PUBLIC_OPERATIONS = Set.of("upload", "archive", "merge_out");
    private static final Set<String> INTERNAL_OPERATIONS = Set.of("rework", "finish", "edit_req", "verify_reject");
    private final RequirementCheckMapper checks;
    private final FileLogReadMapper logs;
    private final FileVersionMapper versions;
    private final FileEntryMapper entries;
    private final DispatchReadMapper dispatch;

    /**
     * 初始化时间线的数据查询依赖。
     * @param checks 上传审核 Mapper
     * @param logs 文件日志 Mapper
     * @param versions 版本查询 Mapper
     * @param entries 文件主表 Mapper
     * @param dispatch 派发查询 Mapper
     */
    public RequirementTimelineController(RequirementCheckMapper checks, FileLogReadMapper logs, FileVersionMapper versions,
                                         FileEntryMapper entries, DispatchReadMapper dispatch) {
        this.checks = checks;
        this.logs = logs;
        this.versions = versions;
        this.entries = entries;
        this.dispatch = dispatch;
    }

    /**
     * 查询需求时间线，公共范围隐藏内部开发记录。
     * @param fileId 需求 ID
     * @param scope 可选的可见范围
     * @return 审核记录、日志、版本和可见的派发信息
     */
    @GetMapping("/timeline/{fileId}")
    @PreAuthorize("@ss.hasPermi('system:file:list')")
    public AjaxResult timeline(@PathVariable String fileId, @RequestParam(required = false) String scope) {
        boolean publicScope = "public".equals(scope);
        var filter = new FileLogRow();
        filter.setFileId(fileId);
        var timeline = new ArrayList<>(logs.list(filter).stream().filter(item -> item.getOperType() != null
                && (PUBLIC_OPERATIONS.contains(item.getOperType())
                    || (!publicScope && INTERNAL_OPERATIONS.contains(item.getOperType())))).toList());
        var history = versions.versions(fileId);
        if (timeline.stream().noneMatch(row -> "upload".equals(row.getOperType()))) {
            var first = history.stream().filter(row -> row.getCreateTime() != null)
                    .min(Comparator.comparing(FileVersionRow::getCreateTime)).orElse(null);
            FileLogRow upload = first == null ? legacyUpload(fileId) : uploadFrom(first);
            if (upload != null) {
                timeline.add(upload);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("checks", checks.checks(fileId));
        result.put("logs", timeline);
        result.put("versions", history.stream().map(this::versionData).toList());
        if (!publicScope) {
            result.put("assigns", dispatch.groupLines(List.of(fileId)));
            result.put("combos", dispatch.comboLines(List.of(fileId)));
        }
        return AjaxResult.success(result);
    }

    /**
     * 根据首次版本记录补齐上传节点。
     * @param version 首次上传版本
     * @return 上传日志节点
     */
    private FileLogRow uploadFrom(FileVersionRow version) {
        var result = new FileLogRow();
        result.setOperType("upload");
        result.setFileId(version.getFileId());
        result.setFileName(version.getOriginalName());
        result.setOperTime(version.getCreateTime());
        result.setOperUserName(version.getCreateBy());
        result.setOperUserNickName(version.getCreateByNickName());
        return result;
    }

    /**
     * 从无历史版本的存量文件补齐上传节点。
     * @param fileId 文件 ID
     * @return 可用的历史上传节点
     */
    private FileLogRow legacyUpload(String fileId) {
        var file = entries.selectById(fileId);
        if (file == null || file.getCreateTime() == null) {
            return null;
        }
        var result = new FileLogRow();
        result.setOperType("upload");
        result.setFileId(fileId);
        result.setFileName(file.getFileName());
        result.setOperTime(file.getCreateTime());
        result.setOperUserName(file.getCreateBy());
        result.setRemark(file.getRemark());
        return result;
    }

    /**
     * 组装时间线中的历史版本字段。
     * @param version 版本记录
     * @return 版本展示信息
     */
    private Map<String, Object> versionData(FileVersionRow version) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("versionId", version.getVersionId());
        row.put("versionNumber", version.getVersionNumber());
        row.put("versionName", version.getVersionName());
        row.put("originalName", version.getOriginalName());
        row.put("auditStatus", version.getAuditStatus());
        row.put("createBy", version.getCreateBy());
        row.put("createByName", Objects.toString(version.getCreateByNickName(), version.getCreateBy()));
        row.put("createTime", version.getCreateTime());
        return row;
    }
}
