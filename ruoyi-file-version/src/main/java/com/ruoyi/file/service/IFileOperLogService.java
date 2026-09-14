package com.ruoyi.file.service;


import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.vo.FileOperLogStatsVo;
import java.util.List;

/**
 * 文件操作记录Service接口
 * 
 * @author ruoyi
 */
public interface IFileOperLogService 
{
    /**
     * 查询文件操作记录
     * 
     * @param operId 文件操作记录主键
     * @return 文件操作记录
     */
    public FileOperLog selectFileOperLogByOperId(Long operId);

    /**
     * 查询文件操作记录列表
     * 
     * @param fileOperLog 文件操作记录
     * @return 文件操作记录集合
     */
    public List<FileOperLog> selectFileOperLogList(FileOperLog fileOperLog);

    /**
     * 新增文件操作记录
     * 
     * @param fileOperLog 文件操作记录
     * @return 结果
     */
    public int insertFileOperLog(FileOperLog fileOperLog);
    public int insertFileOperLog(FileManage fileManage,String logType,String versionId,String versionNumber,String versionName) ;

    /**
     * 写入带「流转前后状态」的业务日志（用于审核 / 归档 / 派发 / 完成等流转类操作）
     *
     * @param fileManage   文件信息
     * @param logType      操作类型（对应 sys_file_oper_log.oper_type）
     * @param versionId    版本ID，可为空
     * @param versionNumber 版本号，可为空
     * @param remark       日志描述（如审核意见）
     * @param beforeStatus 流转前状态（字典 req_status，可为空）
     * @param afterStatus  流转后状态（字典 req_status，可为空）
     * @return 结果
     */
    public int insertFileOperLog(FileManage fileManage, String logType, String versionId, String versionNumber,
                                 String remark, String beforeStatus, String afterStatus);

    /**
     * 修改文件操作记录
     * 
     * @param fileOperLog 文件操作记录
     * @return 结果
     */
    public int updateFileOperLog(FileOperLog fileOperLog);

    /**
     * 批量删除文件操作记录
     * 
     * @param operIds 需要删除的文件操作记录主键集合
     * @return 结果
     */
    public int deleteFileOperLogByOperIds(Long[] operIds);

    /**
     * 清空文件操作记录
     * 
     * @return 结果
     */
    public int cleanFileOperLog();

    /**
     * 删除文件操作记录信息
     * 
     * @param operId 文件操作记录主键
     * @return 结果
     */
    public int deleteFileOperLogByOperId(Long operId);

    /**
     * 统计文件操作记录
     * 
     * @param fileOperLog 文件操作记录
     * @return 统计结果
     */
    public FileOperLogStatsVo selectFileOperLogStats(FileOperLog fileOperLog);
}
