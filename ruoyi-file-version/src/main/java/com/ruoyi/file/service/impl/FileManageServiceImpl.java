package com.ruoyi.file.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileManageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件管理Service业务层处理，按职责委派给各处理器。
 *
 * @author ruoyi
 */
@Service
public class FileManageServiceImpl implements IFileManageService {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileSupport fileSupport;

    @Autowired
    private FileUploadHandler fileUploadHandler;

    @Autowired
    private FileDeleteHandler fileDeleteHandler;

    @Autowired
    private FileQueryHandler fileQueryHandler;

    @Autowired
    private FileTagHandler fileTagHandler;

    @Autowired
    private FileVersionHandler fileVersionHandler;

    @Autowired
    private FilePathHandler filePathHandler;

    /**
     * 新增文件管理
     *
     * @param fileManage 文件管理
     * @return 结果
     */
    @Override
    public int insertFileManage(FileManage fileManage) {
        return fileSupport.insertFileManage(fileManage);
    }

    /**
     * 修改文件管理
     *
     * @param fileManage 文件管理
     * @return 结果
     */
    @Override
    public int updateFileManage(FileManage fileManage) {
        fileManage.setUpdateTime(DateUtils.getNowDate());
        fileManage.setUpdateBy(SecurityUtils.getUsername());
        return fileManageMapper.updateFileManage(fileManage);
    }

    /**
     * 查询文件管理
     *
     * @param fileId 文件管理ID
     * @return 文件管理
     */
    @Override
    public FileManage selectFileManageById(String fileId) {
        return fileQueryHandler.selectFileManageById(fileId);
    }

    /**
     * 查询文件管理列表
     *
     * @param fileManage 文件管理
     * @param pageNum    页码
     * @param pageSize   每页数量
     * @return 文件管理集合
     */
    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage, Integer pageNum, Integer pageSize) {
        return fileQueryHandler.selectFileManageList(fileManage, pageNum, pageSize);
    }

    /**
     * 查询文件管理列表（不带分页）
     *
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    @Override
    public List<FileManage> selectFileManageList(FileManage fileManage) {
        return fileQueryHandler.selectFileManageList(fileManage);
    }

    @Override
    public List<FileManage> listAllFolders() {
        return fileQueryHandler.listAllFolders();
    }

    @Override
    public List<FileManage> listMergeTargets(String parentId) {
        return fileQueryHandler.listMergeTargets(parentId);
    }

    @Override
    public Map<String, Object> matchExistingByName(String fileId) {
        return fileQueryHandler.matchExistingByName(fileId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String resolveOrCreateDirectoryPath(String path) {
        return filePathHandler.resolveOrCreateDirectoryPath(path);
    }

    @Override
    public String resolveDirectoryPath(String path, String createBy) {
        return filePathHandler.resolveDirectoryPath(path, createBy);
    }

    @Override
    public AjaxResult checkReqSeries(String fileName) {
        return fileUploadHandler.checkReqSeries(fileName);
    }

    @Override
    public AjaxResult checkSeriesDuplicate(String displayName, String excludeFileId) {
        return fileUploadHandler.checkSeriesDuplicate(displayName, excludeFileId);
    }

    @Override
    public Map<String, Object> homeSummary() {
        return fileQueryHandler.homeSummary();
    }

    @Override
    public List<FileManage> selectAuditCenterList(FileManage fileManage) {
        return fileQueryHandler.selectAuditCenterList(fileManage);
    }

    @Override
    public List<FileManage> selectAssignableList(FileManage fileManage) {
        return fileQueryHandler.selectAssignableList(fileManage);
    }

    @Override
    public List<FileManage> selectMySubmitList(FileManage fileManage) {
        return fileQueryHandler.selectMySubmitList(fileManage);
    }

    /**
     * 新建文件夹
     *
     * @param fileManage 文件夹信息
     * @param parentPath 父目录路径
     * @return 结果
     */
    @Override
    public AjaxResult createFolder(FileManage fileManage, String parentPath) {
        return filePathHandler.createFolder(fileManage, parentPath);
    }

    /**
     * 批量删除文件管理（包括版本和物理文件）
     *
     * @param fileIds 需要删除的文件管理ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteFileManageAndFileByIds(String[] fileIds) {
        return fileDeleteHandler.deleteFileManageAndFileByIds(fileIds);
    }

    /**
     * 删除文件夹及其所有内容（子文件夹、文件、版本和物理文件）
     *
     * @param folderId 文件夹ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteFolderAndAllContent(String folderId) {
        return fileDeleteHandler.deleteFolderAndAllContent(folderId);
    }

    /**
     * 删除文件管理信息
     *
     * @param fileId 文件管理ID
     * @return 结果
     */
    @Override
    public int deleteFileManageById(String fileId) {
        return fileDeleteHandler.deleteFileManageById(fileId);
    }

    @Override
    public AjaxResult uploadFile(MultipartFile file, FileManage fileManage, String startDirId) {
        return fileUploadHandler.uploadFile(file, fileManage, startDirId);
    }

    @Override
    public AjaxResult uploadFileInDirectory(MultipartFile file, FileManage fileManage, String parentId, String parentPath) {
        return fileUploadHandler.uploadFileInDirectory(file, fileManage, parentId, parentPath);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc, String tags) {
        return fileVersionHandler.uploadFileVersion(file, fileId, versionName, versionDesc, tags);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult replaceArchivedFile(MultipartFile file, String fileId) {
        return fileVersionHandler.replaceArchivedFile(file, fileId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult submitNewRequirement(MultipartFile file, String fileName, String remark) {
        return fileUploadHandler.submitNewRequirement(file, fileName, remark);
    }

    /**
     * 作废文件
     *
     * @param fileIds 需要作废的文件ID
     * @return 结果
     */
    @Override
    public int invalidFileByIds(String[] fileIds) {
        return fileManageMapper.invalidFileByIds(fileIds);
    }

    /**
     * 恢复文件（取消作废）
     *
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    @Override
    public int restoreFileByIds(String[] fileIds) {
        return fileManageMapper.restoreFileByIds(fileIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult moveFile(String fileId, String targetPath) {
        return filePathHandler.moveFile(fileId, targetPath);
    }

    @Override
    public int saveFileTags(String fileId, List<String> tags) {
        return fileTagHandler.saveFileTags(fileId, tags);
    }

    @Override
    public int saveVersionTags(String versionId, String fileId, List<String> tags) {
        return fileTagHandler.saveVersionTags(versionId, fileId, tags);
    }

    @Override
    public int saveFolderTagsWithCascade(String folderId, List<String> tags) {
        return fileTagHandler.saveFolderTagsWithCascade(folderId, tags);
    }

    @Override
    public List<String> selectFileTags(String fileId) {
        return fileTagHandler.selectFileTags(fileId);
    }

    @Override
    public List<String> selectVersionTags(String versionId) {
        return fileTagHandler.selectVersionTags(versionId);
    }

    @Override
    public Map<String, Object> getArchiveInfo(String fileId) {
        return fileQueryHandler.getArchiveInfo(fileId);
    }

    @Override
    public LinkedHashMap<String, FileManage> collectFolderFilesForDownload(String folderId) {
        return fileQueryHandler.collectFolderFilesForDownload(folderId);
    }
}
