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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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
        Set<String> folderPaths = new HashSet<>();
        List<String> physicalPaths = new ArrayList<>();

        for (String fileId : fileIds) {
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage != null) {
                List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);
                collectPhysicalPaths(versions, physicalPaths, folderPaths);

                fileVersionService.deleteFileVersionByFileId(fileId);
                fileDictMapper.deleteFileDictByFileId(fileId);
                fileManageMapper.deleteFileManageById(fileId);
                count++;
            }
        }

        deletePhysicalAfterCommit(physicalPaths, folderPaths);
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

        FileManage folder = fileManageMapper.selectFileManageById(folderId);
        if (folder == null) {
            return 0;
        }

        FileManage query = new FileManage();
        query.setParentId(folderId);
        List<FileManage> children = fileManageMapper.selectFileManageList(query);

        if (children == null || children.isEmpty()) {
            if (folder.getFilePath() != null && !folder.getFilePath().isEmpty()) {
                File physicalFolder = new File(folder.getFilePath());
                if (physicalFolder.exists() && physicalFolder.isDirectory()) {
                    File[] files = physicalFolder.listFiles();
                    if (files != null && files.length > 0) {
                        return -1;
                    }
                }
            }
            fileDictMapper.deleteFileDictByFileId(folderId);
            fileManageMapper.deleteFileManageById(folderId);
            fileOperLogService.insertFileOperLog(folder, "delete_file", null, null, "删除空文件夹：" + folder.getCurrentPath());
            if (folder.getFilePath() != null && !folder.getFilePath().isEmpty()) {
                List<String> folderOnly = new ArrayList<>();
                folderOnly.add(folder.getFilePath());
                deletePhysicalAfterCommit(folderOnly, new HashSet<>());
            }
            return 1;
        } else {
            fileOperLogService.insertFileOperLog(children.get(0), "delete_file", null, null, "删除文件夹及子文件夹：" + children.get(0).getCurrentPath());
        }

        for (FileManage child : children) {
            if ("1".equals(child.getIsFolder())) {
                count += deleteFolderRecursively(child.getFileId());
            } else {
                deleteFileWithAllVersions(child.getFileId());
                count++;
            }
        }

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
        List<FileVersion> versions = fileVersionService.selectFileVersionByFileId(fileId);
        Set<String> folderPaths = new HashSet<>();
        List<String> physicalPaths = new ArrayList<>();
        collectPhysicalPaths(versions, physicalPaths, folderPaths);

        fileVersionService.deleteFileVersionByFileId(fileId);
        fileDictMapper.deleteFileDictByFileId(fileId);
        fileManageMapper.deleteFileManageById(fileId);

        deletePhysicalAfterCommit(physicalPaths, folderPaths);
    }

    private void collectPhysicalPaths(List<FileVersion> versions, List<String> physicalPaths,
                                      Set<String> folderPaths) {
        if (versions == null) {
            return;
        }
        for (FileVersion version : versions) {
            if (version != null && version.getFilePath() != null && !version.getFilePath().isEmpty()) {
                physicalPaths.add(version.getFilePath());
                File physicalFile = new File(version.getFilePath());
                File parentFolder = physicalFile.getParentFile();
                if (parentFolder != null) {
                    folderPaths.add(parentFolder.getAbsolutePath());
                }
            }
        }
    }

    /** DB 提交后再删物理文件；无事务时立即删 */
    private void deletePhysicalAfterCommit(List<String> physicalPaths, Set<String> folderPaths) {
        if ((physicalPaths == null || physicalPaths.isEmpty())
                && (folderPaths == null || folderPaths.isEmpty())) {
            return;
        }
        List<String> paths = physicalPaths == null ? new ArrayList<>() : new ArrayList<>(physicalPaths);
        Set<String> folders = folderPaths == null ? new HashSet<>() : new HashSet<>(folderPaths);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deletePhysicalNow(paths, folders);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deletePhysicalNow(paths, folders);
            }
        });
    }

    private void deletePhysicalNow(List<String> physicalPaths, Set<String> folderPaths) {
        for (String path : physicalPaths) {
            File physicalFile = new File(path);
            if (physicalFile.exists()) {
                physicalFile.delete();
            }
        }
        cleanEmptyFolders(folderPaths);
    }

    /**
     * 清理空文件夹（递归删除空的父文件夹）
     *
     * @param folderPaths 需要检查的文件夹路径集合
     */
    private void cleanEmptyFolders(Set<String> folderPaths) {
        List<String> sortedPaths = new ArrayList<>(folderPaths);
        sortedPaths.sort((a, b) -> b.length() - a.length());

        for (String folderPath : sortedPaths) {
            File folder = new File(folderPath);
            if (folder.exists() && folder.isDirectory()) {
                File[] files = folder.listFiles();
                if (files == null || files.length == 0) {
                    folder.delete();
                    File parentFolder = folder.getParentFile();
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
