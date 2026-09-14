package com.ruoyi.file.service.impl;

import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;

import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileManageMapper;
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

    @Autowired
    private FileManageMapper fileManageMapper;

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

    @Override
    public int updateVersionFileInfo(FileVersion version)
    {
        return fileVersionMapper.updateVersionFileInfo(version);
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
        // 记录涉及的文件ID，用于后续判断“所有版本已删除”时级联删除文件条目
        Set<String> affectedFileIds = new HashSet<>();

        for (String versionId : versionIds) {
            // 1. 获取版本信息
            FileVersion version = fileVersionMapper.selectFileVersionById(versionId);
            if (version != null) {
                if (version.getFileId() != null) {
                    affectedFileIds.add(version.getFileId());
                }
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
                
                // 3. 删除该版本的标签关联
                fileDictMapper.deleteFileDictByVersionId(versionId);

                // 4. 删除版本表数据
                fileVersionMapper.deleteFileVersionById(versionId);

                count++;
            }
        }

        // 5. 所有版本都已删除的文件：级联删除文件条目及其标签，避免残留“无任何版本”的幽灵条目。
        //    并发安全：计数与删除均为幂等操作，多端同时删除时后到者影响 0 行、不报错。
        for (String fileId : affectedFileIds) {
            if (fileVersionMapper.countVersionsByFileId(fileId) == 0) {
                fileDictMapper.deleteFileDictByFileId(fileId);
                fileManageMapper.deleteFileManageById(fileId);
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
        if (list != null && !list.isEmpty()) {
            // 每个版本展示各自标签；该版本无版本级标签时回退文件级（兼容存量数据）
            List<String> fileLevelTags = fileDictMapper.selectDictValuesByFileId(fileId);
            for (FileVersion v : list) {
                List<String> tags = fileDictMapper.selectDictValuesByVersionId(v.getVersionId());
                if (tags == null || tags.isEmpty()) {
                    tags = fileLevelTags;
                }
                v.setTags(tags);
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
