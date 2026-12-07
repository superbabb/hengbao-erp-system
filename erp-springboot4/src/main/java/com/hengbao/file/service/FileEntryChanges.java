package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.FileEntryMapper;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 统一处理事务内文件锁、逻辑目录和标签维护。
 * @author pigzhu
 */
@Service
public class FileEntryChanges {
    private final FileEntryMapper entries;

    /**
     * 初始化文件主表操作依赖。
     * @param entries 文件主表 Mapper
     */
    public FileEntryChanges(FileEntryMapper entries) {
        this.entries = entries;
    }

    /**
     * 锁定文件并检查其存在。
     * @param fileId 文件或目录 ID
     * @return 锁定的文件记录
     */
    public FileRow lock(String fileId) {
        FileRow file = entries.lock(fileId);
        if (file == null) {
            throw new ServiceException("文件不存在");
        }
        return file;
    }

    /**
     * 锁定未作废的需求文件。
     * @param fileId 需求文件 ID
     * @return 锁定的需求文件
     */
    public FileRow lockRequirement(String fileId) {
        FileRow file = lock(fileId);
        if ("1".equals(file.getIsFolder()) || "1".equals(file.getDeleteFlag())) {
            throw new ServiceException("该文件不能执行此操作");
        }
        return file;
    }

    /**
     * 查找逻辑路径指向的有效目录。
     * @param rawPath 待查找的逻辑路径
     * @return 逻辑目录及其归属
     */
    public FileRow directory(String rawPath) {
        String path = directoryPath(rawPath);
        if ("/".equals(path)) {
            var root = new FileRow();
            root.setFileId("root");
            root.setCurrentPath("/");
            return root;
        }
        FileRow directory = entries.directory(path);
        if (directory == null) {
            throw new ServiceException("目标目录不存在");
        }
        return directory;
    }

    /**
     * 规范化文件库的逻辑目录路径。
     * @param rawPath 前端指定的逻辑路径
     * @return 以斜杠开头并结尾的目录路径
     */
    public String directoryPath(String rawPath) {
        String value = Objects.toString(rawPath, "").trim().replace('\\', '/');
        List<String> parts = Arrays.stream(value.split("/")).filter(part -> !part.isEmpty()).toList();
        if (parts.stream().anyMatch(part -> ".".equals(part) || "..".equals(part))) {
            throw new ServiceException("目录路径有误");
        }
        return parts.isEmpty() ? "/" : parts.stream().collect(Collectors.joining("/", "/", "/"));
    }

    /**
     * 保存文件主表改动及更新人。
     * @param file 待保存的文件
     * @param user 执行该操作的账号
     */
    public void update(FileRow file, CurrentUser user) {
        file.setUpdateBy(user.account().getUserName());
        file.setUpdateTime(new Date());
        entries.updateById(file);
    }

    /**
     * 全量保存指定层级的需求标签。
     * @param fileId 文件 ID
     * @param versionId 版本 ID，文件级为 null
     * @param tags 新标签列表
     * @param user 当前认证用户
     */
    public void replaceTags(String fileId, String versionId, List<String> tags, CurrentUser user) {
        entries.clearTags(fileId, versionId);
        tags.stream().filter(StringUtils::hasText).map(String::trim).distinct()
                .forEach(tag -> entries.addTag(IdUtil.getSnowflakeNextIdStr(), fileId, versionId, tag,
                        user.account().getUserName()));
    }
}
