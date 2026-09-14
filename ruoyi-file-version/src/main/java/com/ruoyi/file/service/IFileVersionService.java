package com.ruoyi.file.service;

import com.ruoyi.file.domain.FileVersion;
import java.util.List;

/**
 * 文件版本Service接口
 * 
 * @author ruoyi
 */
public interface IFileVersionService
{
    /**
     * 查询文件版本
     * 
     * @param versionId 文件版本ID
     * @return 文件版本
     */
    public FileVersion selectFileVersionById(String versionId);

    /**
     * 查询文件版本列表
     * 
     * @param fileVersion 文件版本
     * @return 文件版本集合
     */
    public List<FileVersion> selectFileVersionList(FileVersion fileVersion);

    /**
     * 新增文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    public int insertFileVersion(FileVersion fileVersion);

    /**
     * 修改文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    public int updateFileVersion(FileVersion fileVersion);

    /**
     * 替换需求附件时更新当前版本的文件信息（文件名、原始名、路径、大小）
     *
     * @param version 版本信息（需含 versionId）
     * @return 结果
     */
    public int updateVersionFileInfo(FileVersion version);

    /**
     * 批量删除文件版本
     * 
     * @param versionIds 需要删除的文件版本ID
     * @return 结果
     */
    public int deleteFileVersionByIds(String[] versionIds);

    public int deleteFileVersionAndFileByIds(String[] versionIds);

    /**
     * 删除文件版本信息
     * 
     * @param versionId 文件版本ID
     * @return 结果
     */
    public int deleteFileVersionById(String versionId);

    /**
     * 根据文件ID查询版本列表
     * 
     * @param fileId 文件ID
     * @return 版本列表
     */
    public List<FileVersion> selectFileVersionByFileId(String fileId);

    /**
     * 根据文件ID删除所有版本
     * 
     * @param fileId 文件ID
     * @return 结果
     */
    public int deleteFileVersionByFileId(String fileId);



    /**
     * 查询文件的当前版本
     * 
     * @param fileId 文件ID
     * @return 当前版本
     */
    public FileVersion selectCurrentVersionByFileId(String fileId);

    /**
     * 设置当前版本
     * 
     * @param versionId 版本ID
     * @param fileId 文件ID
     * @return 结果
     */
    public int setCurrentVersion(String versionId, String fileId);

    /**
     * 根据文件ID统计版本数量
     * 
     * @param fileId 文件ID
     * @return 版本数量
     */
    public int countVersionsByFileId(String fileId);

    /**
     * 根据文件ID查询最大版本号
     * 
     * @param fileId 文件ID
     * @return 最大版本号
     */
    public String getMaxVersionNumberByFileId(String fileId);

    /**
     * 作废文件版本
     * 
     * @param versionIds 需要作废的文件版本ID
     * @return 结果
     */
    public int invalidFileVersionByIds(String[] versionIds);

    /**
     * 恢复文件版本（取消作废）
     * 
     * @param versionIds 需要恢复的文件版本ID
     * @return 结果
     */
    public int restoreFileVersionByIds(String[] versionIds);

    /**
     * 增加下载次数
     * 
     * @param versionId 版本ID
     * @return 结果
     */
    public int incrementDownloadCount(String versionId);


}
