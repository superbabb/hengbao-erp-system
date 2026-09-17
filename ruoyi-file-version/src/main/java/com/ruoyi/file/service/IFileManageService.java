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
     * 全部目录（只含文件夹）。
     * <p>
     * 归档时选「目标路径」用：前端组装成树，支持逐层展开与全局模糊搜索。
     * 不分页 —— 分页会让搜索只能碰到当前页的目录。
     *
     * @return 目录列表
     */
    public List<FileManage> listAllFolders();

    /**
     * 查询需求中心列表（扁平分页，不含文件夹）
     * <p>
     * 可见状态由 {@code system:file:req:view:*} 权限决定（不再是按角色硬编码）：
     * 有哪个状态的查看权限，就能看哪个状态的 Tab。
     * 管理员不受限。若传入的 auditStatus 不在允许范围内，返回空列表（不做越权窥探）。
     *
     * @param fileManage 查询条件（auditStatus 为空表示「全部」，即该用户可见的所有状态）
     * @return 需求集合
     */
    public List<FileManage> selectReqList(FileManage fileManage);

    /**
     * 首页统计：按登录角色返回一组数量，供首页快捷入口展示
     * <p>
     * 只下发该角色需要的那一组，不是把所有口径都返回 ——
     * 避免商务从接口里看到全局待办数量之类的无关信息。
     *
     * @return 含 role 与对应分组统计的 Map
     */
    public java.util.Map<String, Object> homeSummary();

    /**
     * 审核中心列表：查与当前审核人员相关的需求
     * <p>
     * 与需求中心的关键区别：<b>不做状态可见性过滤</b> ——
     * 审核需要看到相关需求的全生命周期状态（从待审核到开发完成）。
     * <p>
     * 数据范围由 {@code params.auditTab} 决定：
     * <ul>
     *     <li>{@code pending} 待我审核 —— 当前处于待审核（10）的需求；</li>
     *     <li>{@code checked} 我审核过的 —— 存在以本人名义写下的审核记录；</li>
     *     <li>{@code assigned} 我派发的 —— 存在本人做的组级派发记录。</li>
     * </ul>
     *
     * @param fileManage 查询条件（auditTab、分页参数）
     * @return 需求集合
     */
    public List<FileManage> selectAuditCenterList(FileManage fileManage);

    /**
     * 我的提交：查「本人上传」的需求（扁平分页，不含文件夹）
     * <p>
     * 与需求中心的关键区别：<b>不做状态可见性过滤</b> ——
     * 提交方对自己的提交物应当一览无余（含 40 已归档），
     * 不受 {@code system:file:req:view:*} 权限限制；
     * 也不受需求中心的角色视角约束（商务在需求中心看不到已归档池，此处能看到）。
     * <p>
     * 数据范围：非管理员固定为 {@code create_by = 当前登录用户}；
     * 管理员不限制（便于排查，与需求中心口径一致）。
     *
     * @param fileManage 查询条件（auditStatus 为空表示「全部状态」）
     * @return 需求集合
     */
    public List<FileManage> selectMySubmitList(FileManage fileManage);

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
     * 提交需求（「我的提交」页顶端入口）——单个文件，直接进审核。
     * <p>
     * 与 {@link #uploadFileVersion} 的区别：此时还**不知道**这个文件属于哪个需求，
     * 先作为独立需求入库（状态 10），归档时由审核决定它是新需求、
     * 还是某个已有需求的新版本。
     *
     * @param file     单个文件
     * @param fileName 展示文件名（默认填上传时的名字，用户可改）
     * @param remark   备注（可选）
     * @return 结果
     */
    public AjaxResult submitNewRequirement(MultipartFile file, String fileName, String remark);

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
