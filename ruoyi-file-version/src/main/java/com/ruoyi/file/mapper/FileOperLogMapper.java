package com.ruoyi.file.mapper;


import com.ruoyi.file.domain.FileOperLog;
import com.ruoyi.file.domain.vo.FileOperLogStatsVo;
import java.util.List;

/**
 * 文件操作记录Mapper接口
 * 
 * @author ruoyi
 */
public interface FileOperLogMapper {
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

    /**
     * 修改文件操作记录
     * 
     * @param fileOperLog 文件操作记录
     * @return 结果
     */
    public int updateFileOperLog(FileOperLog fileOperLog);

    /**
     * 删除文件操作记录
     * 
     * @param operId 文件操作记录主键
     * @return 结果
     */
    public int deleteFileOperLogByOperId(Long operId);

    /**
     * 批量删除文件操作记录
     * 
     * @param operIds 需要删除的数据主键集合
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
     * 统计文件操作记录
     * 
     * @param fileOperLog 文件操作记录
     * @return 统计结果
     */
    public FileOperLogStatsVo selectFileOperLogStats(FileOperLog fileOperLog);
}
