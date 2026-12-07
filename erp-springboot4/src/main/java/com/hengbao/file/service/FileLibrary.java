package com.hengbao.file.service;

import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.FileQueryMapper;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 处理文件库浏览和目录内搜索，解析目录并补齐有效标签。
 * @author pigzhu
 */
@Service
public class FileLibrary {
    private static final int TAG_BATCH_SIZE = 1000;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private static final Set<String> ARCHIVED_STATUSES = Set.of("40", "50", "60");

    private final FileQueryMapper mapper;

    /**
     * 初始化文件库查询依赖。
     * @param mapper 文件库查询 Mapper
     */
    public FileLibrary(FileQueryMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 解析目录路径，按筛选条件选择普通浏览或目录内搜索。
     * @param query 文件和目录查询条件
     * @return 可显示的文件、目录及其有效标签
     */
    public List<FileRow> list(FileRow query) {
        query.getParams().put("minAuditStatus", "40");
        Object path = query.getParams().get("parentPath");
        if (path instanceof String parentPath && !parentPath.isEmpty()) {
            String parentId = "/".equals(parentPath) ? "root" : mapper.resolveDirectory(parentPath + "/");
            if (parentId == null) {
                return List.of();
            }
            query.setParentId(parentId);
        }

        if (isSearchMode(query)) {
            return searchFileList(query);
        }
        List<FileRow> rows = mapper.selectDirectory(query);
        fillEffectiveTags(rows);
        return rows;
    }

    /**
     * 分批查询文件的有效标签并填入原列表。
     * @param rows 待补充标签的文件记录
     */
    void fillEffectiveTags(List<FileRow> rows) {
        List<String> ids = rows.stream().map(FileRow::getFileId).filter(StringUtils::hasLength).distinct().toList();
        Map<String, List<String>> tags = new HashMap<>();
        for (int offset = 0; offset < ids.size(); offset += TAG_BATCH_SIZE) {
            List<String> batch = ids.subList(offset, Math.min(ids.size(), offset + TAG_BATCH_SIZE));
            for (var tag : mapper.selectTags(batch)) {
                tags.computeIfAbsent(tag.getFileId(), key -> new ArrayList<>()).add(tag.getDictValue());
            }
        }
        rows.forEach(row -> row.setTags(tags.getOrDefault(row.getFileId(), List.of())));
    }

    /**
     * 识别已归档及后续状态的需求。
     * @param status 需求审批状态编码
     * @return 状态为 40、50 或 60 时为 true
     */
    private boolean archivedOrAbove(String status) {
        return status != null && ARCHIVED_STATUSES.contains(status);
    }

    /**
     * 判断是否有项目、文件名、创建人、类型、标签或日期筛选。
     * @param fileManage 文件库查询条件
     * @return 存在搜索条件时为 true
     */
    private boolean isSearchMode(FileRow fileManage) {
        return StringUtils.hasLength(fileManage.getProjectName())
                || StringUtils.hasLength(fileManage.getFileName())
                || StringUtils.hasLength(fileManage.getCreateBy())
                || StringUtils.hasLength(fileManage.getProjectId())
                || StringUtils.hasLength(fileManage.getIsFolder())
                || (fileManage.getTags() != null && !fileManage.getTags().isEmpty())
                || hasDateRange(fileManage);
    }

    /**
     * 搜索当前目录后代，并保留命中项或含命中后代的直接子节点。
     * @param query 目录范围和搜索条件
     * @return 带直接命中及后代命中标记的目录子项
     */
    private List<FileRow> searchFileList(FileRow query) {
        List<FileRow> all = mapper.selectDescendants(query);
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }

        boolean needTagsForMatch = query.getTags() != null && !query.getTags().isEmpty();
        if (needTagsForMatch) {
            fillEffectiveTags(all);
        }
        String currentDirId = query.getParentId();

        boolean nameSatisfiedByAncestor = isNameSatisfiedByPath(query);

        Map<String, FileRow> index = new HashMap<>();
        for (FileRow n : all) {
            index.put(n.getFileId(), n);
        }

        Set<String> matched = new HashSet<>();
        Set<String> containsMatch = new HashSet<>();
        for (FileRow n : all) {
            if (matches(n, query, false)) {
                matched.add(n.getFileId());
                String p = n.getParentId();
                while (p != null && !p.isEmpty() && !p.equals(currentDirId) && index.containsKey(p)) {
                    if (!containsMatch.add(p)) {
                        break;
                    }
                    p = index.get(p).getParentId();
                }
            }
        }

        List<FileRow> result = new ArrayList<>();
        for (FileRow n : all) {
            if (!isChildOf(currentDirId, n.getParentId())) {
                continue;
            }
            boolean visible = nameSatisfiedByAncestor
                    ? matches(n, query, true)
                    : matched.contains(n.getFileId()) || containsMatch.contains(n.getFileId());
            if (visible) {
                n.setIsMatch(matched.contains(n.getFileId()));
                n.setHasMatch(containsMatch.contains(n.getFileId()));
                result.add(n);
            }
        }

        result.sort((a, b) -> {
            int fa = "1".equals(a.getIsFolder()) ? 0 : 1;
            int fb = "1".equals(b.getIsFolder()) ? 0 : 1;
            if (fa != fb) {
                return fa - fb;
            }
            Date ta = a.getCreateTime();
            Date tb = b.getCreateTime();
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        });

        if (!needTagsForMatch) {
            fillEffectiveTags(result);
        }
        return result;
    }

    /**
     * 校验单个节点是否符合名称、项目、标签、日期和状态条件。
     * @param node 待匹配的文件或目录节点
     * @param query 搜索条件
     * @param nameSatisfiedByPath 祖先目录名称是否已满足名称筛选
     * @return 通过当前适用的筛选条件时为 true
     */
    private boolean matches(FileRow node, FileRow query, boolean nameSatisfiedByPath) {
        if (StringUtils.hasLength(query.getProjectName())
                && (node.getProjectName() == null || !node.getProjectName().contains(query.getProjectName()))) {
            return false;
        }
        if (!nameSatisfiedByPath && StringUtils.hasLength(query.getFileName())) {

            String q = query.getFileName();
            boolean nameHit = (node.getFileName() != null && node.getFileName().contains(q))
                    || (node.getCurrentVersionOriginalName() != null && node.getCurrentVersionOriginalName().contains(q));
            if (!nameHit) {
                return false;
            }
        }
        if (StringUtils.hasLength(query.getProjectId())
                && !query.getProjectId().equals(node.getProjectId())) {
            return false;
        }
        if (StringUtils.hasLength(query.getCreateBy())
                && !query.getCreateBy().equals(node.getCreateBy())) {
            return false;
        }
        if (StringUtils.hasLength(query.getIsFolder())
                && !query.getIsFolder().equals(node.getIsFolder())) {
            return false;
        }


        Object minAuditStatus = query.getParams() == null ? null : query.getParams().get("minAuditStatus");
        if (minAuditStatus != null && StringUtils.hasLength(String.valueOf(minAuditStatus))
                && !"1".equals(node.getIsFolder())
                && !archivedOrAbove(node.getAuditStatus())) {
            return false;
        }

        Object hideInvalid = query.getParams() == null ? null : query.getParams().get("hideInvalid");
        if (hideInvalid != null && "1".equals(String.valueOf(hideInvalid))
                && "1".equals(node.getDeleteFlag())) {
            return false;
        }

        if (query.getTags() != null && !query.getTags().isEmpty()) {
            List<String> nodeTags = node.getTags();
            boolean any = false;
            if (nodeTags != null) {
                for (String t : query.getTags()) {
                    if (nodeTags.contains(t)) {
                        any = true;
                        break;
                    }
                }
            }
            if (!any) {
                return false;
            }
        }

        return !hasDateRange(query) || inDateRange(node, query);
    }

    /**
     * 按上海时区的创建日期判断节点位于起止日期内。
     * @param node 待判断的文件或目录节点
     * @param query 包含可选起止日期的查询对象
     * @return 创建日期落在含边界的日期范围内时为 true
     */
    private boolean inDateRange(FileRow node, FileRow query) {
        if (node.getCreateTime() == null) {
            return false;
        }
        Map<String, Object> params = query.getParams();
        String begin = params == null ? null : toStringSafe(params.get("beginTime"));
        String end = params == null ? null : toStringSafe(params.get("endTime"));
        String nodeDate = DATE_FORMAT.format(node.getCreateTime().toInstant());
        if (StringUtils.hasLength(begin) && nodeDate.compareTo(begin.replace("-", "")) < 0) {
            return false;
        }
        return !StringUtils.hasLength(end) || nodeDate.compareTo(end.replace("-", "")) <= 0;
    }

    /**
     * 将可空查询参数转换为字符串。
     * @param o 待转换的参数值
     * @return 字符串结果，输入为 null 时返回 null
     */
    private String toStringSafe(Object o) {
        return o == null ? null : o.toString();
    }

    /**
     * 判断节点的父目录是否为指定目录，兼容根目录的多种标识。
     * @param dirId 待查看的目录 ID
     * @param parentId 节点的父目录 ID
     * @return 节点是该目录直接子项时为 true
     */
    private boolean isChildOf(String dirId, String parentId) {
        if (dirId == null || dirId.isEmpty() || "root".equals(dirId)) {
            return parentId == null || parentId.isEmpty() || "root".equals(parentId);
        }
        return dirId.equals(parentId);
    }

    /**
     * 检查父路径中是否已有目录名称匹配搜索关键字。
     * @param query 包含路径和名称筛选值的查询条件
     * @return 任一路径段包含关键字时为 true，忽略大小写
     */
    private boolean isNameSatisfiedByPath(FileRow query) {
        String fileName = query.getFileName();
        if (!StringUtils.hasLength(fileName) || query.getParams() == null) {
            return false;
        }
        Object rawPath = query.getParams().get("parentPath");
        String parentPath = rawPath == null ? null : String.valueOf(rawPath);
        if (!StringUtils.hasLength(parentPath) || "/".equals(parentPath)) {
            return false;
        }
        String keyword = fileName.trim().toLowerCase();
        if (keyword.isEmpty()) {
            return false;
        }
        for (String seg : parentPath.split("/")) {
            if (seg != null && !seg.trim().isEmpty() && seg.toLowerCase().contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 检查是否指定了起始或结束日期。
     * @param fileManage 文件库查询条件
     * @return 至少一个日期条件非空时为 true
     */
    private boolean hasDateRange(FileRow fileManage) {
        if (fileManage.getParams() == null) {
            return false;
        }
        Object begin = fileManage.getParams().get("beginTime");
        Object end = fileManage.getParams().get("endTime");
        return (begin != null && StringUtils.hasLength(begin.toString()))
                || (end != null && StringUtils.hasLength(end.toString()));
    }
}
