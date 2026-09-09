package com.ruoyi.file.service.impl;

import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;

import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileVersionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文件版本Service业务层处理
 * 
 * @author ruoyi
 */
@Service
public class FileVersionServiceImpl implements IFileVersionService {
    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private FileDictMapper fileDictMapper;

    /**
     * 查询文件版本
     * 
     * @param versionId 文件版本ID
     * @return 文件版本
     */
    @Override
    public FileVersion selectFileVersionById(String versionId)
    {
        return fileVersionMapper.selectFileVersionById(versionId);
    }

    /**
     * 查询文件版本列表
     * 
     * @param fileVersion 文件版本
     * @return 文件版本集合
     */
    @Override
    public List<FileVersion> selectFileVersionList(FileVersion fileVersion)
    {
        return fileVersionMapper.selectFileVersionList(fileVersion);
    }

    /**
     * 新增文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    @Override
    public int insertFileVersion(FileVersion fileVersion)
    {
        fileVersion.setCreateBy(SecurityUtils.getUsername());
        fileVersion.setCreateTime(DateUtils.getNowDate());
        fileVersion.setUpdateBy(SecurityUtils.getUsername());
        fileVersion.setUpdateTime(DateUtils.getNowDate());
        return fileVersionMapper.insertFileVersion(fileVersion);
    }

    /**
     * 修改文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    @Override
    public int updateFileVersion(FileVersion fileVersion)
    {
        return fileVersionMapper.updateFileVersion(fileVersion);
    }

    /**
     * 批量删除文件版本
     * 
     * @param versionIds 需要删除的文件版本ID
     * @return 结果
     */
    @Override
    public int deleteFileVersionByIds(String[] versionIds)
    {
        return fileVersionMapper.deleteFileVersionByIds(versionIds);
    }

    @Override
    @Transactional
    public int deleteFileVersionAndFileByIds(String[] versionIds)
    {
        int count = 0;
        // 记录所有涉及的文件夹路径，用于后续清理
        Set<String> folderPaths = new HashSet<>();

        for (String versionId : versionIds) {
            // 1. 获取版本信息
            FileVersion version = fileVersionMapper.selectFileVersionById(versionId);
            if (version != null) {
                // 2. 删除物理文件
                if (version.getFilePath() != null && !version.getFilePath().isEmpty()) {
                    java.io.File physicalFile = new java.io.File(version.getFilePath());
                    if (physicalFile.exists()) {
                        // 记录父文件夹路径
                        java.io.File parentFolder = physicalFile.getParentFile();
                        if (parentFolder != null) {
                            folderPaths.add(parentFolder.getAbsolutePath());
                        }
                        physicalFile.delete();
                    }
                }
                
                // 3. 删除版本表数据
                fileVersionMapper.deleteFileVersionById(versionId);
                
                count++;
            }
        }

        // 清理空文件夹
        cleanEmptyFolders(folderPaths);

        return count;
    }

    /**
     * 清理空文件夹（递归删除空的父文件夹）
     *
     * @param folderPaths 需要检查的文件夹路径集合
     */
    private void cleanEmptyFolders(Set<String> folderPaths) {
        // 将路径按长度排序，确保子目录先被处理
        List<String> sortedPaths = new ArrayList<>(folderPaths);
        sortedPaths.sort((a, b) -> b.length() - a.length()); // 长路径优先（子目录）

        for (String folderPath : sortedPaths) {
            java.io.File folder = new java.io.File(folderPath);
            if (folder.exists() && folder.isDirectory()) {
                // 检查文件夹是否为空
                java.io.File[] files = folder.listFiles();
                if (files == null || files.length == 0) {
                    // 删除空文件夹
                    folder.delete();
                    // 递归检查父文件夹
                    java.io.File parentFolder = folder.getParentFile();
                    if (parentFolder != null) {
                        Set<String> parentPaths = new HashSet<>();
                        parentPaths.add(parentFolder.getAbsolutePath());
                        cleanEmptyFolders(parentPaths);
                    }
                }
            }
        }
    }

    /**
     * 删除文件版本信息
     * 
     * @param versionId 文件版本ID
     * @return 结果
     */
    @Override
    public int deleteFileVersionById(String versionId)
    {
        return fileVersionMapper.deleteFileVersionById(versionId);
    }

    /**
     * 根据文件ID查询版本列表
     * 
     * @param fileId 文件ID
     * @return 版本列表
     */
    @Override
    public List<FileVersion> selectFileVersionByFileId(String fileId)
    {
        List<FileVersion> list = fileVersionMapper.selectFileVersionByFileId(fileId);
        // 标签填充：当前阶段标签为文件级，所有版本共享同一组标签。
        // 未来若改为“版本级标签独立管理”，只需把这里改为按 versionId 查询（见改造方案文档），并为每个版本单独填充。
        if (list != null && !list.isEmpty()) {
            List<String> tags = fileDictMapper.selectDictValuesByFileId(fileId);
            if (tags != null && !tags.isEmpty()) {
                for (FileVersion v : list) {
                    v.setTags(tags);
                }
            }
        }
        return list;
    }

    /**
     * 根据文件ID删除所有版本
     *
     * @param fileId 文件ID
     * @return 结果
     */
    @Override
    public int deleteFileVersionByFileId(String fileId)
    {
        return fileVersionMapper.deleteFileVersionByFileId(fileId);
    }

    /**
     * 查询文件的当前版本
     * 
     * @param fileId 文件ID
     * @return 当前版本
     */
    @Override
    public FileVersion selectCurrentVersionByFileId(String fileId)
    {
        return fileVersionMapper.selectCurrentVersionByFileId(fileId);
    }

    /**
     * 设置当前版本
     * 
     * @param versionId 版本ID
     * @param fileId 文件ID
     * @return 结果
     */
    @Override
    public int setCurrentVersion(String versionId, String fileId)
    {
        // 所有版本设置为非当前版本
        fileVersionMapper.updateFileVersionToNonCurrent(fileId);
        
        // 设置指定版本为当前版本
        FileVersion version = new FileVersion();
        version.setVersionId(versionId);
        version.setIsCurrent("1");
        return fileVersionMapper.updateFileVersion(version);
    }

    /**
     * 根据文件ID统计版本数量
     * 
     * @param fileId 文件ID
     * @return 版本数量
     */
    @Override
    public int countVersionsByFileId(String fileId)
    {
        return fileVersionMapper.countVersionsByFileId(fileId);
    }

    /**
     * 根据文件ID查询最大版本号
     * 
     * @param fileId 文件ID
     * @return 最大版本号
     */
    @Override
    public String getMaxVersionNumberByFileId(String fileId)
    {
        return fileVersionMapper.getMaxVersionNumberByFileId(fileId);
    }

    /**
     * 作废文件版本
     *
     * @param versionIds 需要作废的文件版本ID
     * @return 结果
     */
    @Override
    public int invalidFileVersionByIds(String[] versionIds) {
        return fileVersionMapper.invalidFileVersionByIds(versionIds);
    }

    /**
     * 恢复文件版本（取消作废）
     *
     * @param versionIds 需要恢复的文件版本ID
     * @return 结果
     */
    @Override
    public int restoreFileVersionByIds(String[] versionIds) {
        return fileVersionMapper.restoreFileVersionByIds(versionIds);
    }

    /**
     * 增加下载次数
     * 
     * @param versionId 版本ID
     * @return 结果
     */
    @Override
    public int incrementDownloadCount(String versionId)
    {
        return fileVersionMapper.incrementDownloadCount(versionId);
    }
}
