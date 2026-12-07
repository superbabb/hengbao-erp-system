package com.hengbao.file.service;

import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.domain.RequirementFileName;
import com.hengbao.file.mapper.FileCatalogMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 组装归档候选、版本和同系列需求的展示数据。
 * @author pigzhu
 */
@Service
public class FileCatalog {
    private final FileCatalogMapper mapper;
    private final FileVersionMapper versions;
    private final FileLibrary library;

    /**
     * 初始化文件目录查询依赖。
     * @param mapper 文件目录 Mapper
     * @param versions 文件版本 Mapper
     * @param library 有效标签服务
     */
    public FileCatalog(FileCatalogMapper mapper, FileVersionMapper versions, FileLibrary library) {
        this.mapper = mapper;
        this.versions = versions;
        this.library = library;
    }

    /**
     * 查询带标签的文件夹列表。
     * @return 目录记录
     */
    public List<FileRow> directories() {
        var rows = mapper.directories();
        library.fillEffectiveTags(rows);
        return rows;
    }

    /**
     * 查询文件历史版本，并为各版本补齐适用标签。
     * @param fileId 文件 ID
     * @return 文件的版本记录
     */
    public List<FileVersionRow> versions(String fileId) {
        var rows = versions.versions(fileId);
        if (rows.isEmpty()) {
            return rows;
        }
        var tags = versions.tags(fileId);
        var fallback = tags.stream().filter(tag -> tag.versionId() == null)
                .map(FileVersionMapper.VersionTag::dictValue).toList();
        var byVersion = tags.stream().filter(tag -> tag.versionId() != null)
                .collect(Collectors.groupingBy(FileVersionMapper.VersionTag::versionId,
                        Collectors.mapping(FileVersionMapper.VersionTag::dictValue, Collectors.toList())));
        rows.forEach(row -> row.setTags(byVersion.getOrDefault(row.getVersionId(), fallback)));
        return rows;
    }

    /**
     * 查询同系列提交并识别未被驳回的重复版本。
     * @param fileName 待提交展示名
     * @param userName 当前登录账号
     * @return 同系列列表与重复版本信息
     */
    public Map<String, Object> series(String fileName, String userName) {
        var name = RequirementFileName.parse(fileName);
        var matches = name.prefix().isEmpty() ? List.<FileRow>of() : mapper.series(name.prefix());
        var rows = matches.stream().sorted(Comparator.comparing(row -> !userName.equals(row.getCreateBy())))
                .map(row -> seriesRow(row, userName)).toList();
        var duplicate = duplicate(name, matches, null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("prefix", name.prefix());
        result.put("versionLabel", name.versionLabel());
        result.put("series", rows);
        result.put("duplicated", duplicate.isPresent());
        duplicate.ifPresent(row -> result.put("duplicatedWith", seriesRow(row, userName)));
        return result;
    }

    /**
     * 查找指定文件名的重复版本。
     * @param fileName 待提交的文件展示名
     * @param excludeFileId 重新提交时排除的文件
     * @return 未驳回的同名版本记录
     */
    public Optional<FileRow> duplicate(String fileName, String excludeFileId) {
        var name = RequirementFileName.parse(fileName);
        return name.prefix().isEmpty() || name.versionLabel() == null ? Optional.empty()
                : duplicate(name, mapper.series(name.prefix()), excludeFileId);
    }

    /**
     * 在同系列文件中查找不包含指定文件的重复版本。
     * @param name 待比较的系列和版本
     * @param rows 同系列文件
     * @param excludeFileId 排除的文件 ID
     * @return 未驳回的重复版本
     */
    private Optional<FileRow> duplicate(RequirementFileName name, List<FileRow> rows, String excludeFileId) {
        return name.versionLabel() == null ? Optional.empty()
                : rows.stream().filter(row -> !Objects.equals(excludeFileId, row.getFileId())
                        && !"20".equals(row.getAuditStatus()) && name.versionLabel().equals(
                                RequirementFileName.parse(row.getCurrentVersionOriginalName()).versionLabel()))
                .findFirst();
    }

    /**
     * 组装同系列预检表格的一行。
     * @param file 同系列需求
     * @param userName 当前登录账号
     * @return 展示信息及当前用户关联标记
     */
    private Map<String, Object> seriesRow(FileRow file, String userName) {
        var version = RequirementFileName.parse(file.getCurrentVersionOriginalName());
        String state = Objects.toString(file.getAuditStatus(), "");
        String label = switch (state) {
            case "10" -> "待审核";
            case "20" -> "已驳回";
            case "30" -> "审核通过";
            case "40", "50", "60" -> "已归档";
            default -> state;
        };
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("fileId", file.getFileId());
        row.put("originalName", file.getCurrentVersionOriginalName());
        row.put("versionLabel", version.versionLabel());
        row.put("versionDisplay", version.versionDisplay());
        row.put("auditStatus", List.of("40", "50", "60").contains(state) ? "40" : state);
        row.put("auditStatusLabel", label);
        row.put("reqCode", file.getReqCode());
        row.put("projectName", file.getProjectName());
        row.put("createTime", file.getCreateTime());
        row.put("createBy", file.getCreateBy());
        row.put("mine", userName.equals(file.getCreateBy()));
        return row;
    }

    /**
     * 查询归档信息并构造下一归档版本的显示值。
     * @param fileId 需求 ID
     * @return 归档信息，文件不存在时为 null
     */
    public Map<String, Object> archiveInfo(String fileId) {
        var info = mapper.archiveInfo(fileId);
        if (info != null) {
            int archived = info.get("archivedVersion") instanceof Number number ? number.intValue() : 0;
            info.put("preSubmitLabel", Objects.toString(info.get("latestOriginalName"), "") + "（版本 " + (archived + 1) + "）");
        }
        return info;
    }

    /**
     * 以当前文件名查找同系列归档目标及其合并可用性。
     * @param fileId 待归档需求 ID
     * @return 匹配结果
     */
    public Map<String, Object> archiveMatch(String fileId) {
        var self = mapper.file(fileId);
        if (self == null) {
            return Map.of("matched", false);
        }
        String display = StringUtils.hasLength(self.getCurrentVersionOriginalName())
                ? self.getCurrentVersionOriginalName() : self.getFileName();
        var source = RequirementFileName.parse(display);
        var target = source.prefix().isEmpty() ? null : mapper.archivedMatch(source.prefix(), fileId);
        if (target == null) {
            return Map.of("matched", false, "prefix", source.prefix());
        }
        library.fillEffectiveTags(List.of(target));
        var targetName = RequirementFileName.parse(target.getCurrentVersionOriginalName());
        var current = versions.current(target.getFileId());
        String shown = current == null ? target.getCurrentVersionNumber() : current.getVersionName();
        if (StringUtils.hasText(shown)) {
            var parsed = RequirementFileName.parse(shown + ".version");
            shown = Objects.toString(parsed.versionLabel(), shown.trim());
        } else {
            shown = target.getCurrentVersionNumber();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matched", true);
        result.put("prefix", source.prefix());
        result.put("fileId", target.getFileId());
        result.put("fileName", target.getCurrentVersionOriginalName());
        result.put("targetPath", target.getCurrentPath());
        result.put("targetDirId", target.getParentId());
        result.put("projectName", target.getProjectName());
        result.put("reqCode", target.getReqCode());
        result.put("tags", target.getTags());
        result.put("currentVersionNumber", shown);
        result.put("currentVersionDisplay", targetName.versionDisplay());
        result.put("canMerge", source.versionLabel() != null && targetName.versionLabel() != null
                && !source.versionLabel().equals(targetName.versionLabel()));
        try {
            result.put("nextVersionNumber", String.valueOf(Math.addExact(Integer.parseInt(shown), 1)));
        } catch (NumberFormatException | ArithmeticException _) {
            // 仅整数版本生成下一版序号。
        }
        return result;
    }
}
