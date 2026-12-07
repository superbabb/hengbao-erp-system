package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.service.FileOperationLog.Action;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 处理文件库目录、批量上传、标签及文件删除。
 * @author pigzhu
 */
@Service
public class FileLibraryChanges {
    private final FileEntryMapper entries;
    private final FileVersionMapper versions;
    private final FileEntryChanges changes;
    private final RequirementLifecycle lifecycle;
    private final RequirementAttachments attachments;
    private final FileOperationLog logs;
    private final FileLibrary library;

    /**
     * 初始化文件库写操作依赖。
     * @param entries 文件主表 Mapper
     * @param versions 文件版本 Mapper
     * @param changes 文件锁和标签服务
     * @param lifecycle 初始版本保存服务
     * @param attachments 附件存储服务
     * @param logs 文件业务日志
     * @param library 文件库查询服务
     */
    public FileLibraryChanges(FileEntryMapper entries, FileVersionMapper versions, FileEntryChanges changes,
                              RequirementLifecycle lifecycle, RequirementAttachments attachments,
                              FileOperationLog logs, FileLibrary library) {
        this.entries = entries;
        this.versions = versions;
        this.changes = changes;
        this.lifecycle = lifecycle;
        this.attachments = attachments;
        this.logs = logs;
        this.library = library;
    }

    /**
     * 在现有目录下创建新文件夹。
     * @param name 新目录名称
     * @param input 目录、项目、备注和标签
     * @param user 当前认证用户
     */
    @Transactional
    public void folder(String name, UploadInput input, CurrentUser user) {
        String original = requireName(name);
        FileRow parent = parent(input);
        String chosen = original;
        for (int seq = 2; entries.countName(parent.getFileId(), chosen, null) > 0; seq++) {
            chosen = original + "(" + seq + ")";
        }
        createFolder(parent, chosen, input, user);
    }

    /**
     * 将一个批次成员保存到所选目录或其相对路径。
     * @param file 批次中的上传文件
     * @param input 目录、项目、备注和标签
     * @param folders 是否保留上传相对目录
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 单个文件的上传结果
     */
    @Transactional
    public AjaxResult upload(MultipartFile file, UploadInput input, boolean folders, CurrentUser user, String ip) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要上传的文件");
        }
        FileRow parent = parent(input);
        String name = Objects.toString(file.getOriginalFilename(), "").replace('\\', '/');
        if (folders) {
            String[] parts = name.split("/", -1);
            for (int index = 0; index < parts.length - 1; index++) {
                String segment = requireName(parts[index]);
                var existing = entries.directory(parent.getCurrentPath() + segment + "/");
                if (existing != null) {
                    parent = existing;
                } else {
                    if (entries.countName(parent.getFileId(), segment, null) != 0) {
                        throw new ServiceException("目标目录已有同名对象");
                    }
                    parent = createFolder(parent, segment, input, user);
                }
            }
        }
        String display = RequirementLifecycle.displayName(name, "");
        if (entries.countName(parent.getFileId(), display, null) != 0) {
            if (input.retryUpload()) {
                return AjaxResult.success().with("skipped", true);
            }
            throw new ServiceException("目标目录已有同名文件");
        }
        lifecycle.checkDuplicate(display, null);
        var row = lifecycle.persistUpload(file, display, input.remark(), parent, input.projectName(), input.tags(),
                user.account().isAdmin() ? "60" : "10", user, ip);
        return AjaxResult.success().with("fileId", row.getFileId()).with("message", "已上传");
    }

    /**
     * 移动文件或文件夹的逻辑位置。
     * @param fileId 来源对象 ID
     * @param targetPath 目标父目录路径
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void move(String fileId, String targetPath, CurrentUser user, String ip) {
        var file = changes.lock(fileId);
        var target = changes.directory(targetPath);
        boolean folder = "1".equals(file.getIsFolder());
        String before = file.getCurrentPath();
        String destination = target.getCurrentPath();
        String original = file.getFileName();
        if (folder) {
            if (!StringUtils.hasText(before) || "/".equals(before) || "root".equals(target.getFileId())) {
                throw new ServiceException("请选择有效的目标目录");
            }
            if (destination.startsWith(before) || fileId.equals(target.getFileId())) {
                throw new ServiceException("不能移动到自身目录下");
            }
            if (entries.countName(target.getFileId(), original, fileId) != 0) {
                throw new ServiceException("目标目录已有同名文件夹");
            }
            destination += original + "/";
            file.setFilePath(destination);
        } else {
            int dot = original.lastIndexOf('.');
            String base = dot > 0 ? original.substring(0, dot) : original;
            String extension = dot > 0 ? original.substring(dot) : "";
            String name = original;
            for (int seq = 1; entries.countName(target.getFileId(), name, fileId) != 0; seq++) {
                name = base + "（" + seq + "）" + extension;
            }
            file.setFileName(name);
        }
        file.setParentId(target.getFileId());
        file.setCurrentPath(destination);
        changes.update(file, user);
        if (folder && !destination.equals(before)) {
            entries.moveDescendants(before, destination, fileId);
        }
        logs.record(file, user, ip, new Action("move", null, null, "移动文件", null, null));
    }

    /**
     * 返回当前版本生效的文件标签。
     * @param fileId 文件或目录 ID
     * @return 有效标签列表
     */
    public List<String> tags(String fileId) {
        var file = entries.selectById(fileId);
        if (file == null) {
            throw new ServiceException("文件不存在");
        }
        library.fillEffectiveTags(List.of(file));
        return file.getTags();
    }

    /**
     * 设置文件当前版本标签，文件夹标签同步到其子项。
     * @param fileId 文件或目录 ID
     * @param tags 新标签
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void tag(String fileId, List<String> tags, CurrentUser user, String ip) {
        var file = changes.lock(fileId);
        applyTags(file, tags, user, new HashSet<>());
        file.setTags(tags);
        logs.record(file, user, ip, new Action("set_tag", null, null, "更新文件标签", null, null));
    }

    /**
     * 批量作废或恢复文件记录。
     * @param fileIds 文件 ID 集合
     * @param restore 是否恢复文件
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void changeValidity(List<String> fileIds, boolean restore, CurrentUser user, String ip) {
        for (String id : fileIds.stream().distinct().sorted().toList()) {
            var file = changes.lock(id);
            file.setDeleteFlag(restore ? "0" : "1");
            changes.update(file, user);
            logs.record(file, user, ip, new Action(restore ? "restore" : "invalid", null, null,
                    restore ? "恢复文件" : "作废文件", null, null));
        }
    }

    /**
     * 删除允许移除的文件、历史版本及目录后代。
     * @param fileIds 文件或目录 ID
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void remove(List<String> fileIds, CurrentUser user, String ip) {
        if (fileIds.isEmpty()) {
            throw new ServiceException("请选择要删除的文件");
        }
        Set<String> removed = new HashSet<>();
        for (String id : fileIds.stream().distinct().sorted().toList()) {
            removeTree(id, user, ip, removed);
        }
    }

    /**
     * 查询上传或新建目录指定的父目录。
     * @param input 上传目录定位参数
     * @return 指定父目录记录
     */
    private FileRow parent(UploadInput input) {
        var parent = changes.directory(input.parentPath());
        if (StringUtils.hasText(input.parentId()) && !input.parentId().equals(parent.getFileId())) {
            throw new ServiceException("父目录已变化，请刷新后重试");
        }
        return parent;
    }

    /**
     * 持久化一个逻辑文件夹和标签。
     * @param parent 父目录
     * @param name 文件夹名称
     * @param input 项目、备注和标签
     * @param user 当前认证用户
     * @return 新文件夹记录
     */
    private FileRow createFolder(FileRow parent, String name, UploadInput input, CurrentUser user) {
        var folder = new FileRow();
        var now = new Date();
        folder.setFileId(IdUtil.getSnowflakeNextIdStr());
        folder.setParentId(parent.getFileId());
        folder.setProjectId(parent.getProjectId());
        folder.setProjectName(StringUtils.hasText(input.projectName()) ? input.projectName() : parent.getProjectName());
        folder.setFileName(name);
        folder.setIsFolder("1");
        folder.setDeleteFlag("0");
        folder.setFileSize(0L);
        folder.setCurrentPath(parent.getCurrentPath() + name + "/");
        folder.setFilePath(folder.getCurrentPath());
        folder.setRemark(input.remark());
        folder.setCreateBy(user.account().getUserName());
        folder.setCreateTime(now);
        folder.setUpdateBy(user.account().getUserName());
        folder.setUpdateTime(now);
        entries.insert(folder);
        changes.replaceTags(folder.getFileId(), null, input.tags(), user);
        return folder;
    }

    /**
     * 验证逻辑目录名为单一路径段。
     * @param raw 待校验的目录名称
     * @return 去除首尾空白的目录名称
     */
    private String requireName(String raw) {
        String name = Objects.toString(raw, "").trim();
        if (name.isEmpty() || name.length() > 200 || name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")
                || ".".equals(name) || "..".equals(name)) {
            throw new ServiceException("目录名称有误");
        }
        return name;
    }

    /**
     * 按目录层级同步标签。
     * @param file 待处理的文件或目录
     * @param tags 需要写入的标签
     * @param user 当前认证用户
     * @param seen 已处理的对象 ID
     */
    private void applyTags(FileRow file, List<String> tags, CurrentUser user, Set<String> seen) {
        if (!seen.add(file.getFileId())) {
            return;
        }
        boolean folder = "1".equals(file.getIsFolder());
        var version = folder ? null : versions.current(file.getFileId());
        changes.replaceTags(file.getFileId(), version == null ? null : version.getVersionId(), tags, user);
        if (folder) {
            for (FileRow child : entries.children(file.getFileId())) {
                applyTags(changes.lock(child.getFileId()), tags, user, seen);
            }
        }
    }

    /**
     * 先处理子项，再移除目录或文件记录。
     * @param id 待移除的对象 ID
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @param removed 已访问的对象 ID
     */
    private void removeTree(String id, CurrentUser user, String ip, Set<String> removed) {
        if (!StringUtils.hasText(id) || !removed.add(id)) {
            return;
        }
        var file = entries.lock(id);
        if (file == null) {
            return;
        }
        FileVersionChanges.requireUnlocked(file, user);
        if ("1".equals(file.getIsFolder())) {
            for (var child : entries.children(id)) {
                removeTree(child.getFileId(), user, ip, removed);
            }
        } else {
            versions.versions(id).forEach(version -> attachments.removeAfterCommit(version.getFilePath()));
            versions.delete(Wrappers.<FileVersionRow>lambdaQuery().eq(FileVersionRow::getFileId, id));
            attachments.removeAfterCommit(file.getFilePath());
        }
        logs.record(file, user, ip, new Action("delete", null, null, "删除文件", null, null));
        entries.deleteTags(id);
        entries.deleteById(id);
    }

    /**
     * 文件库上传和新建目录的公共参数。
     * @author pigzhu
     */
    public record UploadInput(String parentId, String parentPath, String projectName, String remark,
                              List<String> tags, boolean retryUpload) {}
}
