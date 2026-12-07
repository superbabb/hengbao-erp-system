package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.domain.RequirementFileName;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.service.FileOperationLog.Action;
import com.hengbao.file.service.RequirementLifecycle.Submitted;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 维护需求版本、归档件替换和版本标签。
 * @author pigzhu
 */
@Service
public class FileVersionChanges {
    private final FileEntryMapper entries;
    private final FileVersionMapper versions;
    private final FileEntryChanges changes;
    private final RequirementAttachments attachments;
    private final FileLibrary library;
    private final FileOperationLog logs;
    private final ApplicationEventPublisher events;

    /**
     * 初始化文件版本操作依赖。
     * @param entries 文件主表 Mapper
     * @param versions 文件版本 Mapper
     * @param changes 文件锁和标签服务
     * @param attachments 附件存储服务
     * @param library 有效标签服务
     * @param logs 文件业务日志
     * @param events 审核通知事件发布器
     */
    public FileVersionChanges(FileEntryMapper entries, FileVersionMapper versions, FileEntryChanges changes,
                              RequirementAttachments attachments, FileLibrary library, FileOperationLog logs,
                              ApplicationEventPublisher events) {
        this.entries = entries;
        this.versions = versions;
        this.changes = changes;
        this.attachments = attachments;
        this.library = library;
        this.logs = logs;
        this.events = events;
    }

    /**
     * 上传版本，按需求状态决定立即生效或等待审核。
     * @param fileId 文件 ID
     * @param upload 上传的附件
     * @param description 版本说明
     * @param tags 可选的逗号分隔版本标签
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 新版本序号和是否需要审核
     */
    @Transactional
    public AjaxResult upload(String fileId, MultipartFile upload, String description, String tags,
                             CurrentUser user, String ip) {
        var file = changes.lockRequirement(fileId);
        boolean archived = RequirementLifecycle.released(file.getAuditStatus());
        ensureNoPending(fileId, archived);
        boolean admin = user.account().isAdmin();
        boolean requireAudit = archived && !admin;
        library.fillEffectiveTags(List.of(file));
        var chosenTags = tags == null ? file.getTags() : Arrays.asList(tags.split(","));
        var version = newVersion(file, upload, description, admin ? "60" : requireAudit ? "10" : "40", user);
        if (!requireAudit) {
            syncCurrent(file, version, admin);
            if (admin) {
                file.setAuditStatus("60");
            }
        }
        changes.replaceTags(fileId, version.getVersionId(), chosenTags, user);
        changes.update(file, user);
        logs.record(file, user, ip, new Action("upload", version.getVersionId(), version.getVersionNumber(),
                description, null, version.getAuditStatus()));
        if (requireAudit) {
            events.publishEvent(new Submitted(fileId, version.getOriginalName(), user.account().getNickName()));
        }
        return AjaxResult.success().with("versionNumber", version.getVersionNumber()).with("requireAudit", requireAudit);
    }

    /**
     * 更换归档需求附件并保留旧版本，已派发记录指向新版本。
     * @param fileId 已归档需求 ID
     * @param upload 新归档附件
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 新版本号及改绑数量
     */
    @Transactional
    public AjaxResult replaceArchived(String fileId, MultipartFile upload, CurrentUser user, String ip) {
        var file = changes.lockRequirement(fileId);
        if (!RequirementLifecycle.released(file.getAuditStatus())) {
            throw new ServiceException("只能替换已归档需求");
        }
        ensureNoPending(fileId, true);
        var previous = versions.current(fileId);
        library.fillEffectiveTags(List.of(file));
        String status = previous != null && StringUtils.hasText(previous.getAuditStatus())
                ? previous.getAuditStatus() : file.getAuditStatus();
        var version = newVersion(file, upload, "归档件替换", status, user);
        syncCurrent(file, version, false);
        changes.replaceTags(fileId, version.getVersionId(), file.getTags(), user);
        changes.update(file, user);
        int rebound = entries.rebindAssignments(fileId, version.getVersionId());
        logs.record(file, user, ip, new Action("replace_archived", version.getVersionId(),
                version.getVersionNumber(), "替换归档件", null, null));
        return AjaxResult.success().with("versionNumber", version.getVersionNumber()).with("reboundAssigns", rebound);
    }

    /**
     * 更新指定版本的标签。
     * @param versionId 版本 ID
     * @param tags 新标签
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void tag(String versionId, List<String> tags, CurrentUser user, String ip) {
        var file = changes.lock(findVersion(versionId).getFileId());
        var version = findVersion(versionId, file.getFileId());
        changes.replaceTags(file.getFileId(), versionId, tags, user);
        logs.record(file, user, ip, new Action("set_tag", versionId, version.getVersionNumber(), "修改版本标签", null, null));
    }

    /**
     * 查询指定版本保存的标签。
     * @param versionId 版本 ID
     * @return 版本级标签值
     */
    public List<String> tags(String versionId) {
        var version = findVersion(versionId);
        return versions.tags(version.getFileId()).stream().filter(tag -> versionId.equals(tag.versionId()))
                .map(FileVersionMapper.VersionTag::dictValue).toList();
    }

    /**
     * 将指定版本作废、恢复或删除。
     * @param ids 目标版本 ID
     * @param mutation 版本操作类型
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void mutate(List<String> ids, Mutation mutation, CurrentUser user, String ip) {
        var byFile = new TreeMap<String, List<String>>();
        ids.stream().distinct().map(this::findVersion).forEach(version ->
                byFile.computeIfAbsent(version.getFileId(), _ -> new java.util.ArrayList<>()).add(version.getVersionId()));
        for (var group : byFile.entrySet()) {
            var file = changes.lock(group.getKey());
            requireUnlocked(file, user);
            for (String id : group.getValue()) {
                var version = findVersion(id, file.getFileId());
                if (mutation == Mutation.DELETE) {
                    entries.clearTags(file.getFileId(), id);
                    versions.deleteById(id);
                    attachments.removeAfterCommit(version.getFilePath());
                } else {
                    versions.update(null, Wrappers.<FileVersionRow>lambdaUpdate().eq(FileVersionRow::getVersionId, id)
                            .set(FileVersionRow::getDeleteFlag, mutation == Mutation.RESTORE ? "0" : "1")
                            .set(FileVersionRow::getUpdateTime, new Date()));
                }
                logs.record(file, user, ip, new Action(mutation.operation, id, version.getVersionNumber(),
                        mutation.description, null, null));
            }
            if (mutation == Mutation.DELETE) {
                reconcile(file, user);
            }
        }
    }

    /**
     * 切换可编辑需求的当前版本。
     * @param fileId 需求 ID
     * @param versionId 要生效的版本
     * @param user 当前认证用户
     */
    @Transactional
    public void current(String fileId, String versionId, CurrentUser user) {
        var file = changes.lockRequirement(fileId);
        requireUnlocked(file, user);
        var version = findVersion(versionId, fileId);
        if ("1".equals(version.getDeleteFlag())) {
            throw new ServiceException("作废版本不能生效");
        }
        syncCurrent(file, version, true);
        changes.update(file, user);
    }

    /**
     * 当前版本移除后将文件指向剩余有效版本或清除空文件。
     * @param file 文件记录
     * @param user 当前认证用户
     */
    private void reconcile(FileRow file, CurrentUser user) {
        var remaining = versions.versions(file.getFileId());
        if (remaining.isEmpty()) {
            entries.deleteTags(file.getFileId());
            entries.deleteById(file.getFileId());
            return;
        }
        if (remaining.stream().noneMatch(version -> "1".equals(version.getIsCurrent()))) {
            remaining.stream().filter(version -> !"1".equals(version.getDeleteFlag())).findFirst().ifPresent(version -> {
                syncCurrent(file, version, true);
                changes.update(file, user);
            });
        }
    }

    /**
     * 写入新附件及版本记录。
     * @param file 所属需求
     * @param upload 版本附件
     * @param description 版本说明
     * @param status 初始版本状态
     * @param user 当前认证用户
     * @return 新增的版本
     */
    private FileVersionRow newVersion(FileRow file, MultipartFile upload, String description, String status, CurrentUser user) {
        var saved = attachments.store(upload);
        String name = RequirementLifecycle.displayName(upload.getOriginalFilename(), "");
        String number = Integer.toString(versions.nextNumber(file.getFileId()));
        var version = new FileVersionRow();
        version.setVersionId(IdUtil.getSnowflakeNextIdStr());
        version.setFileId(file.getFileId());
        version.setVersionNumber(number);
        version.setVersionName(Objects.toString(RequirementFileName.parse(name).versionDisplay(), "版本" + number));
        version.setVersionDesc(description);
        version.setIsCurrent("0");
        version.setDeleteFlag("0");
        version.setDownloadCount(0L);
        version.setAuditStatus(status);
        version.setCreateBy(user.account().getUserName());
        version.setCreateTime(new Date());
        RequirementLifecycle.setAttachment(version, saved, name);
        versions.insert(version);
        return version;
    }

    /**
     * 设置当前版本并同步主表路径和大小。
     * @param file 所属需求
     * @param version 当前版本
     * @param updateName 是否同步文件展示名
     */
    private void syncCurrent(FileRow file, FileVersionRow version, boolean updateName) {
        versions.setCurrent(file.getFileId(), version.getVersionId());
        file.setFilePath(version.getFilePath());
        file.setFileSize(version.getFileSize());
        file.setFileType(RequirementAttachments.extension(version.getFilePath()));
        if (updateName) {
            file.setFileName(version.getOriginalName());
        }
    }

    /**
     * 检查归档需求是否已有待审核的新版本。
     * @param fileId 需求 ID
     * @param archived 是否按已归档需求校验
     */
    private void ensureNoPending(String fileId, boolean archived) {
        if (archived && !versions.byStatus(fileId, "10").isEmpty()) {
            throw new ServiceException("需求已有待审核版本");
        }
    }

    /**
     * 阻止普通用户修改归档需求的版本内容。
     * @param file 所属文件
     * @param user 当前认证用户
     */
    static void requireUnlocked(FileRow file, CurrentUser user) {
        if (!user.account().isAdmin() && !"1".equals(file.getIsFolder())
                && (!StringUtils.hasText(file.getAuditStatus()) || RequirementLifecycle.released(file.getAuditStatus()))) {
            throw new ServiceException("归档需求的附件已锁定");
        }
    }

    /**
     * 查询指定版本。
     * @param versionId 版本 ID
     * @return 版本记录
     */
    private FileVersionRow findVersion(String versionId) {
        var version = versions.selectById(versionId);
        if (version == null) {
            throw new ServiceException("版本不存在");
        }
        return version;
    }

    /**
     * 查询版本并校验其当前归属。
     * @param versionId 版本 ID
     * @param fileId 文件 ID
     * @return 对应文件的版本记录
     */
    private FileVersionRow findVersion(String versionId, String fileId) {
        var version = findVersion(versionId);
        if (!fileId.equals(version.getFileId())) {
            throw new ServiceException("版本不属于该文件");
        }
        return version;
    }

    /**
     * 文件版本的作废、恢复和删除操作。
     * @author pigzhu
     */
    public enum Mutation {
        INVALIDATE("invalid_version", "作废版本"),
        RESTORE("restore_version", "恢复版本"),
        DELETE("delete_version", "删除版本");

        private final String operation;
        private final String description;

        /**
         * 定义版本变更对应的日志信息。
         * @param operation 业务日志操作码
         * @param description 日志说明
         */
        Mutation(String operation, String description) {
            this.operation = operation;
            this.description = description;
        }
    }
}
