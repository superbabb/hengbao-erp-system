package com.ruoyi.file.service.impl;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.mapper.FileDictMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文件与文件夹的删除，含物理文件清理与空目录回收。
 */
@Component
public class FileDeleteHandler {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileDictMapper fileDictMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /**
     * 批量删除文件管理（包括版本和物理文件）
     *
     * @param fileIds 需要删除的文件管理ID
     * @return 结果
     */
    @Transactional
    public int deleteFileManageAndFileByIds(String[] fileIds) {
        int count = 0;
        // 记录所有涉及的文件夹路径，用于后续清理
        Set<String> folderPaths = new HashSet<>();

        for (String fileId : fileIds) {
            // 1. 获取文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage != null) {
                // 2. 获取该文件的所有版本
                List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);

                // 3. 删除所有版本的物理文件
                for (FileVersion version : versions) {
                    if (version != null && version.getFilePath() != null && !version.getFilePath().isEmpty()) {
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
                }

                // 4. 删除版本表数据
                fileVersionService.deleteFileVersionByFileId(fileId);

                // 5. 删除文件标签关联
                fileDictMapper.deleteFileDictByFileId(fileId);

                // 5. 删除文件管理表数据
                fileManageMapper.deleteFileManageById(fileId);

                count++;
            }
        }

        // 清理空文件夹
        cleanEmptyFolders(folderPaths);

        return count;
    }

    /**
     * 删除文件夹及其所有内容（子文件夹、文件、版本和物理文件）
     *
     * @param folderId 文件夹ID
     * @return 结果
     */
    @Transactional
    public int deleteFolderAndAllContent(String folderId) {
        return deleteFolderRecursively(folderId);
    }

    /**
     * 删除单个文件管理记录
     *
     * @param fileId 文件管理ID
     * @return 结果
     */
    public int deleteFileManageById(String fileId) {
        return fileManageMapper.deleteFileManageById(fileId);
    }

    /**
     * 递归删除文件夹
     *
     * @param folderId 文件夹ID
     * @return 删除的文件/文件夹数量
     */
    private int deleteFolderRecursively(String folderId) {
        int count = 0;

        // 文件夹不存在时直接返回 0
        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null) {
            return 0;
        }

        // 1. 获取该文件夹下的所有子项（文件和子文件夹）
        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);

        // 无子项：删除物理目录及其记录
        if (children == null || children.isEmpty()) {
            // 物理目录非空时返回 -1
            if (folder.getFilePath() != null && !folder.getFilePath().isEmpty()) {
                File physicalFolder = new File(folder.getFilePath());
                if (physicalFolder.exists() && physicalFolder.isDirectory()) {
                    // 检查是否为空文件夹
                    File[] files = physicalFolder.listFiles();
                    if (files == null || files.length == 0) {
                        physicalFolder.delete();
                    } else {
                        return -1;
                    }
                }
            }
            fileDictMapper.deleteFileDictByFileId(folderId);
            fileManageMapper.deleteFileManageById(folderId);
            fileOperLogService.insertFileOperLog(folder, "delete_file", null, null, "删除空文件夹：" + folder.getCurrentPath());
            return 1;
        } else {
            fileOperLogService.insertFileOperLog(children.get(0), "delete_file", null, null, "删除文件夹及子文件夹：" + children.get(0).getCurrentPath());
        }

        // 2. 递归处理每个子项
        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                // 递归删除子文件夹
                count += deleteFolderRecursively(child.getFileId());
            } else {
                // 删除文件（包括版本和物理文件）
                deleteFileWithAllVersions(child.getFileId());
                count++;
            }
        }

        // 3. 删除当前文件夹记录及标签关联
        fileDictMapper.deleteFileDictByFileId(folderId);
        fileManageMapper.deleteFileManageById(folderId);
        count++;

        return count;
    }

    /**
     * 删除单个文件及其所有版本和物理文件
     *
     * @param fileId 文件ID
     */
    private void deleteFileWithAllVersions(String fileId) {
        // 获取该文件的所有版本
        List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);

        // 记录所有涉及的文件夹路径，用于后续清理
        Set<String> folderPaths = new HashSet<>();

        // 删除所有版本的物理文件
        for (FileVersion version : versions) {
            if (version != null && version.getFilePath() != null && !version.getFilePath().isEmpty()) {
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
        }

        // 删除版本表数据
        fileVersionService.deleteFileVersionByFileId(fileId);

        // 删除文件标签关联
        fileDictMapper.deleteFileDictByFileId(fileId);

        // 删除文件管理表数据
        fileManageMapper.deleteFileManageById(fileId);

        // 清理空文件夹
        cleanEmptyFolders(folderPaths);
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
}
