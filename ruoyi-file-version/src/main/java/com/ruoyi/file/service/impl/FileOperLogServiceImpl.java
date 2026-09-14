package com.ruoyi.file.service.impl;

import java.util.Date;
import java.util.List;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.vo.FileOperLogStatsVo;
import com.ruoyi.file.mapper.FileOperLogMapper;
import com.ruoyi.file.service.IFileOperLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 文件操作记录Service业务层处理
 * 
 * @author ruoyi
 */
@Service
public class FileOperLogServiceImpl implements IFileOperLogService {
    @Autowired
    private FileOperLogMapper fileOperLogMapper;

    @Override
    public int insertFileOperLog(FileOperLog fileOperLog) {
        String operId = String.valueOf(IdUtil.getSnowflake().nextId());
        fileOperLog.setOperId(operId);


        fileOperLog.setOperUserId(SecurityUtils.getUserId());
        fileOperLog.setOperUserName(SecurityUtils.getUsername());
        fileOperLog.setOperUserNickName(SecurityUtils.getLoginUser().getUser().getNickName());

        fileOperLog.setOperIp(IpUtils.getIpAddr(ServletUtils.getRequest()));
        fileOperLog.setOperTime(new Date());


        fileOperLog.setCreateBy(SecurityUtils.getUsername());
        fileOperLog.setCreateTime(new Date());
        fileOperLog.setUpdateBy(SecurityUtils.getUsername());
        fileOperLog.setUpdateTime(new Date());
        return fileOperLogMapper.insertFileOperLog(fileOperLog);
    }

    @Override
    public int insertFileOperLog(FileManage fileManage,String logType,String versionId,String versionNumber,String versionName) {
        return insertFileOperLog(buildFileOperLog(fileManage, logType, versionId, versionNumber, versionName));
    }

    @Override
    public int insertFileOperLog(FileManage fileManage, String logType, String versionId, String versionNumber,
                                 String remark, String beforeStatus, String afterStatus) {
        FileOperLog fileOperLog = buildFileOperLog(fileManage, logType, versionId, versionNumber, remark);
        fileOperLog.setBeforeStatus(beforeStatus);
        fileOperLog.setAfterStatus(afterStatus);
        return insertFileOperLog(fileOperLog);
    }

    /**
     * 由文件信息 + 日志参数构建日志对象（供两个重载共用）
     */
    private FileOperLog buildFileOperLog(FileManage fileManage, String logType, String versionId,
                                         String versionNumber, String remark) {
        FileOperLog fileOperLog = new FileOperLog();
        fileOperLog.setFileId(fileManage.getFileId());
        fileOperLog.setProjectName(fileManage.getProjectName());
        // 多标签：逗号拼接记录到日志（冗余字段）
        fileOperLog.setBusinessType(fileManage.getTags() == null || fileManage.getTags().isEmpty()
                ? "" : String.join(",", fileManage.getTags()));
        fileOperLog.setFileName(fileManage.getCurrentPath() + fileManage.getFileName());

        fileOperLog.setVersionId(versionId);
        fileOperLog.setVersionNumber(versionNumber);

        fileOperLog.setFileSize(fileManage.getFileSize());
        fileOperLog.setOperType(logType);

        fileOperLog.setRemark(remark);
        return fileOperLog;
    }

    @Override
    public int deleteFileOperLogByOperIds(Long[] operIds) {
        return fileOperLogMapper.deleteFileOperLogByOperIds(operIds);
    }

    @Override
    public int cleanFileOperLog() {
        return fileOperLogMapper.cleanFileOperLog();
    }

    @Override
    public int deleteFileOperLogByOperId(Long operId)
    {
        return fileOperLogMapper.deleteFileOperLogByOperId(operId);
    }

    @Override
    public int updateFileOperLog(FileOperLog fileOperLog)
    {
        return fileOperLogMapper.updateFileOperLog(fileOperLog);
    }

    @Override
    public FileOperLog selectFileOperLogByOperId(Long operId) {
        return fileOperLogMapper.selectFileOperLogByOperId(operId);
    }

    @Override
    public List<FileOperLog> selectFileOperLogList(FileOperLog fileOperLog) {
        return fileOperLogMapper.selectFileOperLogList(fileOperLog);
    }

    @Override
    public FileOperLogStatsVo selectFileOperLogStats(FileOperLog fileOperLog) {
        return fileOperLogMapper.selectFileOperLogStats(fileOperLog);
    }
}
