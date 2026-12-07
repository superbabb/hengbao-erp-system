package com.hengbao.file.service;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.service.FileOperationLog.Action;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 查找可下载附件，并流式传输单个文件或 ZIP 文件。
 * @author pigzhu
 */
@Service
@Slf4j
public class FileDownloadService {
    private final FileEntryMapper entries;
    private final FileVersionMapper versions;
    private final RequirementAttachments attachments;
    private final FileOperationLog logs;

    /**
     * 初始化附件下载依赖。
     * @param entries 文件目录 Mapper
     * @param versions 版本 Mapper
     * @param attachments 物理附件服务
     * @param logs 业务日志服务
     */
    public FileDownloadService(FileEntryMapper entries, FileVersionMapper versions,
                               RequirementAttachments attachments, FileOperationLog logs) {
        this.entries = entries;
        this.versions = versions;
        this.attachments = attachments;
        this.logs = logs;
    }

    /**
     * 解析文件的当前版本或文件夹内的附件。
     * @param fileId 文件或目录 ID
     * @return 单文件或目录压缩包
     */
    public Transfer file(String fileId) {
        FileRow file = entries.selectById(fileId);
        requireAvailable(file);
        if ("1".equals(file.getIsFolder())) {
            return archive(List.of(fileId), safeName(file.getFileName()) + ".zip");
        }
        return single(file, versions.current(fileId));
    }

    /**
     * 查找指定历史版本的物理文件。
     * @param versionId 文件版本 ID
     * @return 可下载的版本附件
     */
    public Transfer version(String versionId) {
        FileVersionRow version = versions.selectById(versionId);
        if (version == null) {
            throw new ServiceException("文件版本不存在");
        }
        var file = entries.selectById(version.getFileId());
        requireAvailable(file);
        return single(file, version);
    }

    /**
     * 将多个文件和目录组成可流式下载的 ZIP。
     * @param ids 文件或目录 ID
     * @param name 压缩包名称
     * @return ZIP 下载元数据
     */
    public Transfer archive(List<String> ids, String name) {
        List<Item> items = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        Set<String> ancestors = new HashSet<>();
        for (String id : ids.stream().filter(StringUtils::hasText).distinct().toList()) {
            collect(entries.selectById(id), "", items, paths, ancestors);
        }
        if (items.isEmpty()) {
            throw new ServiceException("没有可下载的文件");
        }
        return new Transfer(name, true, items);
    }

    /**
     * 将文件或压缩包内容写入响应输出流。
     * @param transfer 已校验的附件清单
     * @param output 响应输出流
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @throws IOException 读取附件或写入响应失败
     */
    public void write(Transfer transfer, OutputStream output, CurrentUser user, String ip) throws IOException {
        if (transfer.zip()) {
            try (var zip = new ZipOutputStream(output)) {
                for (Item item : transfer.items()) {
                    zip.putNextEntry(new ZipEntry(item.name()));
                    Files.copy(item.path(), zip);
                    zip.closeEntry();
                }
            }
        } else {
            Files.copy(transfer.items().getFirst().path(), output);
            output.flush();
        }
        for (Item item : transfer.items()) {
            if (item.version() == null) {
                continue;
            }
            try {
                versions.downloaded(item.version().getVersionId());
                logs.record(item.file(), user, ip, new Action("download", item.version().getVersionId(),
                        item.version().getVersionNumber(), "下载文件", null, null));
            } catch (RuntimeException exception) {
                log.warn("下载日志写入失败，文件 ID={}", item.file().getFileId(), exception);
            }
        }
    }

    /**
     * 解析一个可下载文件。
     * @param file 文件记录
     * @param version 下载的版本
     * @return 单文件传输信息
     */
    private Transfer single(FileRow file, FileVersionRow version) {
        Item item = item(file, version, "");
        return new Transfer(item.name(), false, List.of(item));
    }

    /**
     * 查找版本附件并生成下载名称。
     * @param file 所属文件
     * @param version 下载版本
     * @param prefix ZIP 内部目录前缀
     * @return 可读的下载项
     */
    private Item item(FileRow file, FileVersionRow version, String prefix) {
        if (version == null || "1".equals(version.getDeleteFlag()) || "20".equals(version.getAuditStatus())) {
            throw new ServiceException("没有可下载的版本");
        }
        String stored = StringUtils.hasText(version.getFilePath()) ? version.getFilePath()
                : "1".equals(version.getIsCurrent()) ? file.getFilePath() : null;
        String name = safeName(StringUtils.hasText(version.getOriginalName()) ? version.getOriginalName() : file.getFileName());
        return new Item(prefix + name, attachments.readable(stored), file, version);
    }

    /**
     * 遍历目录并收集有效的附件下载项。
     * @param file 当前文件或目录
     * @param prefix ZIP 内部目录前缀
     * @param items 待写入的下载项
     * @param paths 已用的 ZIP 条目名
     * @param ancestors 当前访问路径中的目录 ID
     */
    private void collect(FileRow file, String prefix, List<Item> items, Set<String> paths, Set<String> ancestors) {
        if (file == null || "1".equals(file.getDeleteFlag()) || !ancestors.add(file.getFileId())) {
            return;
        }
        try {
            if ("1".equals(file.getIsFolder())) {
                String folder = prefix + safeName(file.getFileName()) + "/";
                for (var child : entries.children(file.getFileId())) {
                    collect(child, folder, items, paths, ancestors);
                }
            } else {
                var item = item(file, versions.current(file.getFileId()), prefix);
                String name = item.name();
                for (int i = 2; !paths.add(name); i++) {
                    int dot = item.name().lastIndexOf('.');
                    name = dot > prefix.length() ? item.name().substring(0, dot) + "(" + i + ")" + item.name().substring(dot)
                            : item.name() + "(" + i + ")";
                }
                items.add(new Item(name, item.path(), item.file(), item.version()));
            }
        } catch (ServiceException exception) {
            log.debug("跳过不可下载的附件，文件 ID={}，原因={}", file.getFileId(), exception.getMessage());
        } finally {
            ancestors.remove(file.getFileId());
        }
    }

    /**
     * 校验数据库记录仍可下载。
     * @param file 文件记录
     */
    private void requireAvailable(FileRow file) {
        if (file == null || "1".equals(file.getDeleteFlag())) {
            throw new ServiceException("文件不存在或已作废");
        }
    }

    /**
     * 清理下载名称中的路径分隔符及控制字符。
     * @param raw 存储的文件名或目录名
     * @return 安全的单级名称
     */
    String safeName(String raw) {
        String name = Objects.toString(raw, "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return name.isEmpty() || ".".equals(name) || "..".equals(name) ? "附件" : name;
    }

    /**
     * 下载包的文件名和附件清单。
     * @author pigzhu
     */
    public record Transfer(String name, boolean zip, List<Item> items) {}

    /**
     * 单个附件在下载包中的路径和业务来源。
     * @author pigzhu
     */
    public record Item(String name, Path path, FileRow file, FileVersionRow version) {}
}
