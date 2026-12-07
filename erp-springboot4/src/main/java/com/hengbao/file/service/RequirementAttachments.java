package com.hengbao.file.service;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.file.mapper.FileEntryMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 在配置的附件目录中读写文件，并在事务回滚时清理本次上传。
 * @author pigzhu
 */
@Service
@Slf4j
public class RequirementAttachments {
    private final String configuredRoot;
    private final FileEntryMapper entries;

    /**
     * 初始化附件根目录配置。
     * @param configuredRoot 本地或共享附件根目录
     * @param entries 附件引用查询 Mapper
     */
    public RequirementAttachments(@Value("${erp.files.root:}") String configuredRoot, FileEntryMapper entries) {
        this.configuredRoot = configuredRoot;
        this.entries = entries;
    }

    /**
     * 写入上传文件并登记事务回滚清理。
     * @param file 上传文件
     * @return 写入的物理路径、大小和扩展名
     */
    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要上传的文件");
        }
        String extension = extension(file.getOriginalFilename());
        Path path = null;
        try {
            Path root = root();
            Files.createDirectories(root);
            Path directory = Files.createDirectories(root.resolve("erp4"));
            if (!directory.toRealPath().startsWith(root.toRealPath())) {
                throw new ServiceException("附件目录无效");
            }
            String suffix = extension.isEmpty() ? "" : "." + extension;
            path = directory.resolve(UUID.randomUUID() + suffix);
            try (var in = file.getInputStream()) {
                Files.copy(in, path);
            }
            registerRollback(path);
            return new Stored(path, file.getSize(), extension);
        } catch (IOException exception) {
            deleteQuietly(path);
            log.warn("保存需求附件失败", exception);
            throw new ServiceException("附件保存失败");
        }
    }

    /**
     * 根据已存储的路径查找附件，校验真实路径属于配置的根目录。
     * @param stored 数据库中的附件路径
     * @return 可以读取的附件路径
     */
    public Path readable(String stored) {
        if (stored == null || stored.isBlank()) {
            throw new ServiceException("附件不存在");
        }
        try {
            Path base = root().toRealPath();
            Path given = Path.of(stored.startsWith("/profile/") ? stored.substring("/profile/".length()) : stored);
            Path actual = (given.isAbsolute() ? given : base.resolve(given)).toRealPath();
            if (!actual.startsWith(base) || !Files.isRegularFile(actual)) {
                throw new ServiceException("附件路径无效");
            }
            return actual;
        } catch (IOException | InvalidPathException _) {
            throw new ServiceException("附件不存在或不可读");
        }
    }

    /**
     * 清理上传事务回滚时未进入数据库的附件。
     * @param path 本次上传写入的路径
     */
    private void registerRollback(Path path) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 在事务确定回滚后删除新文件。
             * @param status 事务完成状态
             */
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    deleteQuietly(path);
                }
            }
        });
    }

    /**
     * 在事务提交后移除指定附件。
     * @param stored 已被拒绝或替换的附件路径
     */
    public void removeAfterCommit(String stored) {
        if (stored == null || stored.isBlank()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 删除根目录内且已经失效的附件。
             */
            @Override
            public void afterCommit() {
                try {
                    if (entries.pathReferences(stored) == 0) {
                        deleteQuietly(readable(stored));
                    }
                } catch (ServiceException _) {
                    // 附件缺失或位于配置目录之外。
                } catch (RuntimeException exception) {
                    log.warn("检查附件引用失败", exception);
                }
            }
        });
    }

    /**
     * 解析运行环境配置的附件根目录。
     * @return 绝对目录路径
     */
    private Path root() {
        if (configuredRoot.isBlank()) {
            throw new ServiceException("未配置附件目录");
        }
        try {
            Path path = Path.of(configuredRoot);
            if (path.isAbsolute()) {
                return path.normalize();
            }
        } catch (InvalidPathException _) {
            // 无效路径统一返回配置错误。
        }
        throw new ServiceException("附件目录配置有误");
    }

    /**
     * 尝试删除已确定可清理的物理文件。
     * @param path 文件路径
     */
    private void deleteQuietly(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException exception) {
                log.warn("清理需求附件失败", exception);
            }
        }
    }

    /**
     * 提取可用于物理文件名的扩展名。
     * @param name 上传文件的原始名称
     * @return 小写扩展名，无有效扩展名时为空
     */
    static String extension(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        String suffix = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return suffix.matches("[a-z0-9]{1,12}") ? suffix : "";
    }

    /**
     * 已保存的附件元数据。
     * @author pigzhu
     */
    public record Stored(Path path, long size, String extension) {}
}
