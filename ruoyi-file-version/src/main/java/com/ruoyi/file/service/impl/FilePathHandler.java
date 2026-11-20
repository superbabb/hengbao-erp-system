package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import cn.hutool.core.util.IdUtil;
import com.github.pagehelper.PageHelper;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileManageMapper;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目录路径的建立与解析、文件移动及同名冲突重命名。
 */
@Component
public class FilePathHandler {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileTagHandler fileTagHandler;

    /**
     * 新建文件夹
     *
     * @param fileManage 文件夹信息
     * @param parentPath 父目录路径
     * @return 结果
     */
    public AjaxResult createFolder(FileManage fileManage, String parentPath) {
        String folderName = fileManage.getFileName();
        if (StringUtils.isEmpty(folderName)) {
            return AjaxResult.error("文件夹名称不能为空");
        }
        folderName = folderName.trim();
        if (folderName.isEmpty()) {
            return AjaxResult.error("文件夹名称不能为空");
        }

        // 计算文件夹所在父路径前缀（以 / 开头、以 / 结尾），后面再拼自身名称
        String parentPathPrefix;
        if (StringUtils.isEmpty(parentPath) || "/".equals(parentPath)) {
            parentPathPrefix = "/";
            fileManage.setParentId("root");
        } else {
            String cleanParent = parentPath.startsWith("/") ? parentPath.substring(1) : parentPath;
            parentPathPrefix = "/" + cleanParent + "/";
            if (StringUtils.isEmpty(fileManage.getParentId())) {
                fileManage.setParentId("root");
            }
        }

        // 允许同级重名：自动追加序号后缀，如 文件夹(2)、文件夹(3)，直到不冲突
        String finalFolderName = folderName;
        int seq = 1;
        while (true) {
            FileManage query = new FileManage();
            query.setCurrentPath(parentPathPrefix + finalFolderName + "/");
            query.setFileName(finalFolderName);
            FileManage exist = fileManageMapper.selectDirectoryByPathAndName(query);
            if (exist == null) {
                break;
            }
            seq++;
            finalFolderName = folderName + "(" + seq + ")";
        }
        String currentPath = parentPathPrefix + finalFolderName + "/";

        FileManage folder = new FileManage();
        folder.setFileId(String.valueOf(IdUtil.getSnowflake().nextId()));
        folder.setParentId(fileManage.getParentId());
        folder.setProjectName(fileManage.getProjectName());
        folder.setFileName(finalFolderName);
        folder.setIsFolder("1");
        // 文件夹不参与需求流转，状态置空（区别于文件的「待审核」）
        folder.setAuditStatus(null);
        folder.setFileType("");
        folder.setFileSize(0L);
        folder.setCurrentPath(currentPath);
        folder.setFilePath(currentPath);
        folder.setRemark(fileManage.getRemark());

        folder.setCreateBy(SecurityUtils.getUsername());
        folder.setCreateTime(DateUtils.getNowDate());
        folder.setUpdateBy(SecurityUtils.getUsername());
        folder.setUpdateTime(DateUtils.getNowDate());

        fileManageMapper.insertFileManage(folder);
        fileTagHandler.saveFileTags(folder.getFileId(), fileManage.getTags());
        return AjaxResult.success("新建文件夹成功：" + finalFolderName);
    }

    /**
     * 按路径逐级解析目录，缺失的层级新建
     *
     * @param path 目录路径
     * @return 末级目录 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public String resolveOrCreateDirectoryPath(String path) {
        if (StringUtils.isEmpty(path)) {
            return null;
        }
        String normalized = path.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }
        // 归档不允许落在根目录
        if ("/".equals(normalized)) {
            return null;
        }

        // 目录已存在时直接返回其 ID
        String existing = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (existing != null) {
            return existing;
        }

        /* 逐级解析路径：已存在的层级复用目录 ID，缺失的层级新建 */
        String[] parts = normalized.substring(1, normalized.length() - 1).split("/");
        String parentId = "root";
        String currentPath = "/";
        for (String dirName : parts) {
            if (StringUtils.isEmpty(dirName)) {
                continue;
            }
            String childPath = currentPath + dirName + "/";
            String found = resolveDirectoryPath(childPath, SecurityUtils.getUsername());
            if (found != null) {
                parentId = found;
            } else {
                FileManage parent = fileManageMapper.selectFileManageById(parentId);
                FileManage dir = new FileManage();
                dir.setFileId(String.valueOf(IdUtil.getSnowflake().nextId()));
                dir.setParentId(parentId);
                dir.setFileName(dirName);
                dir.setIsFolder("1");
                // 文件夹不参与需求流转
                dir.setAuditStatus(null);
                dir.setFileType("");
                dir.setFileSize(0L);
                dir.setCurrentPath(childPath);
                dir.setFilePath(childPath);
                // 项目名随父目录级联
                if (parent != null) {
                    dir.setProjectName(parent.getProjectName());
                }
                dir.setCreateBy(SecurityUtils.getUsername());
                dir.setCreateTime(DateUtils.getNowDate());
                fileManageMapper.insertFileManage(dir);
                parentId = dir.getFileId();
            }
            currentPath = childPath;
        }
        return parentId;
    }

    /**
     * 解析目录路径，获取最终目录ID
     *
     * @param path     目录路径，格式如：/dir1/dir2/dir3/
     * @param createBy 创建者
     * @return 目录ID，如果路径无效返回null
     */
    public String resolveDirectoryPath(String path, String createBy) {
        try {
            // 清除分页状态，确保辅助查询不受影响
            PageHelper.clearPage();

            // 1.构建查询条件
            FileManage dirQuery = new FileManage();
            dirQuery.setIsFolder("1");
            dirQuery.setCurrentPath(path);

            // 查询目录
            List<FileManage> dirList = fileManageMapper.selectFileManageList(dirQuery);

            if (dirList == null || dirList.isEmpty()) {
                return null;
            } else {
                return dirList.get(0).getFileId();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 修改文件路径（移动到目标目录，仅更新逻辑目录归属，不移动物理文件）
     *
     * @param fileId     文件ID
     * @param targetPath 目标目录路径（以 / 开头、以 / 结尾）
     * @return 结果
     */
    public AjaxResult moveFile(String fileId, String targetPath) {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null) {
            return AjaxResult.error("文件不存在");
        }
        // 文件夹走单独分支：改路径要连带搬整棵子树
        if ("1".equals(fileManage.getIsFolder())) {
            return moveFolder(fileManage, targetPath);
        }
        if (StringUtils.isEmpty(targetPath)) {
            return AjaxResult.error("目标路径不能为空");
        }
        // 规范化目标路径：以 / 开头、以 / 结尾
        String normalized = targetPath.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }
        // 解析目标目录 ID
        String targetParentId = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (targetParentId == null) {
            return AjaxResult.error("目标目录不存在，请先创建该目录");
        }
        String originalName = fileManage.getFileName();
        fileManage.setCurrentPath(normalized);
        fileManage.setParentId(targetParentId);
        // 同名冲突检测：目标目录下已存在同名文件/文件夹时，自动加（1）、（2）…
        String newName = resolveConflictFileName(targetParentId, originalName, fileId);
        fileManage.setFileName(newName);
        fileManage.setUpdateBy(SecurityUtils.getUsername());
        fileManage.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(fileManage);
        if (!Objects.equals(newName, originalName)) {
            return AjaxResult.success("修改路径成功，目标目录存在同名文件，已自动重命名为 " + newName);
        }
        return AjaxResult.success("修改路径成功");
    }

    /**
     * 文件夹修改路径：换目标父目录，并把整棵子树的 current_path 前缀一起换掉。
     * <p>
     * 目标只能是已存在的文件夹（即新父目录），不支持直接移到根。
     * 同名不自动改名：文件改名只影响一行，文件夹改名会让整棵子树路径全变。
     * 事务在调用方（FileManageServiceImpl.moveFile）开启 —— 同类内部调用不会走代理。
     *
     * @param folder     待移动的文件夹
     * @param targetPath 目标父目录路径（含尾斜杠）
     * @return 结果
     */
    public AjaxResult moveFolder(FileManage folder, String targetPath) {
        if (StringUtils.isEmpty(targetPath)) {
            return AjaxResult.error("目标路径不能为空");
        }
        String normalized = targetPath.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (!normalized.endsWith("/")) {
            normalized = normalized + "/";
        }

        String folderId = folder.getFileId();
        String oldPath = folder.getCurrentPath();
        if (StringUtils.isEmpty(oldPath)) {
            return AjaxResult.error("该文件夹没有路径信息，无法移动");
        }
        String folderName = folder.getFileName();

        // 目标父目录必须存在
        String targetParentId = resolveDirectoryPath(normalized, SecurityUtils.getUsername());
        if (targetParentId == null) {
            return AjaxResult.error("目标目录不存在，请先创建该目录");
        }

        String newPath = normalized + folderName + "/";

        // 原地不动直接返回，避免无意义的批量更新
        if (Objects.equals(newPath, oldPath)) {
            return AjaxResult.success("路径未变化");
        }
        // 防环：目标不能是自己，也不能是自己的子孙
        if (normalized.equals(oldPath) || normalized.startsWith(oldPath)) {
            return AjaxResult.error("不能把文件夹移动到它自身或其子文件夹下");
        }
        if (folderId.equals(targetParentId)) {
            return AjaxResult.error("不能把文件夹移动到它自身或其子文件夹下");
        }

        // 同名文件夹不自动改名
        if (fileManageMapper.countFolderByNameAndParent(targetParentId, folderName, folderId) > 0) {
            return AjaxResult.error("目标目录下已存在同名文件夹「" + folderName + "」");
        }

        String user = SecurityUtils.getUsername();
        fileManageMapper.updateFolderLocation(folderId, targetParentId, newPath, user);
        // 子孙按前缀批量前移（含文件与子文件夹）
        fileManageMapper.updateDescendantPaths(oldPath, newPath);
        return AjaxResult.success("修改路径成功");
    }

    /**
     * 移动文件时解析目标目录下不冲突的文件名，同名时自动加（1）、（2）…
     *
     * @param parentId      目标父目录ID
     * @param fileName      原文件名
     * @param excludeFileId 需要排除的文件ID（自身）
     * @return 不冲突的文件名
     */
    private String resolveConflictFileName(String parentId, String fileName, String excludeFileId) {
        if (fileName == null || fileName.isEmpty()) {
            return fileName;
        }
        // 原名不冲突则直接返回
        if (!hasNameConflict(parentId, fileName, excludeFileId)) {
            return fileName;
        }
        String baseName = FilenameUtils.getBaseName(fileName);
        String extension = FilenameUtils.getExtension(fileName);
        String extPart = extension == null || extension.isEmpty() ? "" : "." + extension;
        int index = 1;
        String candidate;
        do {
            candidate = baseName + "（" + index + "）" + extPart;
            index++;
        } while (hasNameConflict(parentId, candidate, excludeFileId));
        return candidate;
    }

    /**
     * 判断目标父目录下是否已存在同名文件/文件夹（排除自身）
     *
     * @param parentId      目标父目录ID
     * @param fileName      文件名
     * @param excludeFileId 需要排除的文件ID（自身）
     * @return true 表示存在同名冲突
     */
    private boolean hasNameConflict(String parentId, String fileName, String excludeFileId) {
        List<FileManage> list = fileManageMapper.selectFileManageByParentIdAndFileName(parentId, fileName);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (FileManage f : list) {
            if (f.getFileId() != null && f.getFileId().equals(excludeFileId)) {
                continue;
            }
            return true;
        }
        return false;
    }
}
