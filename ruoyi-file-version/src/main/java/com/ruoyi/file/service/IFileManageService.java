package com.ruoyi.file.service;

import java.util.LinkedHashMap;
import java.util.List;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.FileManage;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件管理Service接口
 * 
 * @author ruoyi
 */
public interface IFileManageService
{
    /**
     * 查询文件管理
     * 
     * @param fileId 文件管理ID
     * @return 文件管理
     */
    public FileManage selectFileManageById(String fileId);

    /**
     * 查询文件管理列表（带分页）
     *
     * @param fileManage 文件管理
     * @param pageNum 页码
     * @param pageSize 每页数量
     * @return 文件管理集合
     */
    public List<FileManage> selectFileManageList(FileManage fileManage, Integer pageNum, Integer pageSize);
    
    /**
     * 查询文件管理列表（不带分页）
     *
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    public List<FileManage> selectFileManageList(FileManage fileManage);

    /**
     * 查询需求中心列表（扁平分页，不含文件夹）
     * <p>
     * 按当前登录角色决定可见状态集合与数据范围：
     * 审核 = 待审核 / 已驳回 / 审核通过；商务 = 待审核 / 已驳回 / 审核通过 / 开发中 / 已完成（仅本人上传）；
     * 技术 = 审核通过 / 已归档 / 开发中 / 已完成；管理员 = 全部。
     * 若传入的 auditStatus 不在该角色的允许范围内，返回空列表（不做越权窥探）。
     *
     * @param fileManage 查询条件（auditStatus 为空表示「全部」，即该角色可见的所有状态）
     * @return 需求集合
     */
    public List<FileManage> selectReqList(FileManage fileManage);

    /**
     * 新增文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int insertFileManage(FileManage fileManage);

    /**
     * 新建文件夹
     *
     * @param fileManage 文件夹信息
     * @param parentPath 父目录路径
     * @return 结果
     */
    public AjaxResult createFolder(FileManage fileManage, String parentPath);

    /**
     * 修改文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int updateFileManage(FileManage fileManage);

    /**
     * 批量删除文件管理（包括版本和物理文件）
     *
     * @param fileIds 需要删除的文件管理ID
     * @return 结果
     */
    public int deleteFileManageAndFileByIds(String[] fileIds);

    /**
     * 删除文件夹及其所有内容（包括子文件夹、文件、版本和物理文件）
     *
     * @param folderId 文件夹ID
     * @return 结果
     */
    public int deleteFolderAndAllContent(String folderId);

    /**
     * 删除文件管理信息
     * 
     * @param fileId 文件管理ID
     * @return 结果
     */
    public int deleteFileManageById(String fileId);

    /**
     * 上传文件并保存记录
     * 
     * @param file 上传的文件
     * @param fileManage 文件信息
     * @return 结果
     */
    public AjaxResult uploadFile(MultipartFile file, FileManage fileManage);

    /**
     * 在指定目录下上传文件并保存记录
     *
     * @param file 上传的文件
     * @param fileManage 文件信息
     * @param parentId 父目录ID
     * @param parentPath 父目录路径
     * @return 结果
     */
    public AjaxResult uploadFileInDirectory(MultipartFile file, FileManage fileManage, String parentId, String parentPath);

    /**
     * @param file 上传的文件
     * @param fileId 文件ID
     * @param versionName 版本名称
     * @param versionDesc 版本描述
     * @param tags 新版本标签（逗号分隔，可为空）
     * @return 结果
     */
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc, String tags);

    /**
     * 作废文件
     * 
     * @param fileIds 需要作废的文件ID
     * @return 结果
     */
    public int invalidFileByIds(String[] fileIds);

    /**
     * 恢复文件（取消作废）
     * 
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    public int restoreFileByIds(String[] fileIds);

    /**
     * 修改文件路径（移动到目标目录）
     *
     * @param fileId 文件ID
     * @param targetPath 目标目录路径（以 / 开头、以 / 结尾）
     * @return 结果
     */
    public AjaxResult moveFile(String fileId, String targetPath);

    /**
     * 保存文件标签（全量覆盖）
     *
     * @param fileId 文件ID
     * @param tags   标签值列表
     * @return 结果
     */
    public int saveFileTags(String fileId, List<String> tags);

    /**
     * 保存版本标签（全量覆盖，仅作用于指定版本）
     *
     * @param versionId 版本ID
     * @param fileId    文件ID
     * @param tags      标签值列表
     * @return 结果
     */
    public int saveVersionTags(String versionId, String fileId, List<String> tags);

    /**
     * 设置文件夹标签并级联到所有子文件/子文件夹（仅追加它们缺失的新增标签）
     *
     * @param folderId 文件夹ID
     * @param tags     标签值列表
     * @return 结果
     */
    public int saveFolderTagsWithCascade(String folderId, List<String> tags);

    /**
     * 查询文件标签值列表
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    public List<String> selectFileTags(String fileId);

    /**
     * 查询指定版本的标签值列表
     *
     * @param versionId 版本ID
     * @return 标签值列表
     */
    public List<String> selectVersionTags(String versionId);

    /**
     * 递归收集文件夹下的所有文件（含子文件夹），用于下载打包
     *
     * @param folderId 文件夹ID
     * @return 有序 Map：zip 内相对路径（含文件夹名/文件名） -> 文件信息
     */
    public LinkedHashMap<String, FileManage> collectFolderFilesForDownload(String folderId);


}
