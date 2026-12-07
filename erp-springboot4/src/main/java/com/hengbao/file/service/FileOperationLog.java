package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileLogRow;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.FileOperationMapper;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * 记录文件操作的对象、执行人和状态变化。
 * @author pigzhu
 */
@Service
public class FileOperationLog {
    private final FileOperationMapper mapper;
    private final FileLibrary library;

    /**
     * 初始化文件业务日志依赖。
     * @param mapper 日志 Mapper
     * @param library 文件标签服务
     */
    public FileOperationLog(FileOperationMapper mapper, FileLibrary library) {
        this.mapper = mapper;
        this.library = library;
    }

    /**
     * 记录一次文件或版本操作。
     * @param file 文件快照
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @param action 操作编码、关联版本和状态
     */
    public void record(FileRow file, CurrentUser user, String ip, Action action) {
        var now = new Date();
        var log = new FileLogRow();
        log.setOperId(IdUtil.getSnowflakeNextIdStr());
        log.setFileId(file.getFileId());
        log.setVersionId(action.versionId());
        log.setVersionNumber(action.versionNumber());
        log.setProjectName(file.getProjectName());
        if (file.getTags() == null) {
            library.fillEffectiveTags(List.of(file));
        }
        log.setBusinessType(String.join(",", file.getTags()));
        log.setFileName(Objects.toString(file.getCurrentPath(), "") + Objects.toString(file.getFileName(), ""));
        log.setFileSize(file.getFileSize());
        log.setOperType(action.type());
        log.setOperUserId(user.account().getUserId());
        log.setOperUserName(user.account().getUserName());
        log.setOperUserNickName(user.account().getNickName());
        log.setOperIp(ip);
        log.setOperTime(now);
        log.setBeforeStatus(action.before());
        log.setAfterStatus(action.after());
        log.setRemark(action.remark());
        log.setCreateBy(user.account().getUserName());
        log.setCreateTime(now);
        log.setUpdateBy(user.account().getUserName());
        log.setUpdateTime(now);
        mapper.insert(log);
    }

    /**
     * 文件业务日志的操作、版本和状态信息。
     * @author pigzhu
     */
    public record Action(String type, String versionId, String versionNumber, String remark, String before, String after) {}
}
