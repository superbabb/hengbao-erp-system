package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileManage;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;

/**
 * 文件管理Mapper接口
 * 
 * @author ruoyi
 */
public interface FileManageMapper {
    /**
     * 查询文件管理
     * 
     * @param fileId 文件管理ID
     * @return 文件管理
     */
    FileManage selectFileManageById(String fileId);

    /**
     * 把需求行锁住（SQL Server 的 UPDLOCK），用于把并发的收口请求串行化。
     * <p>
     * 必须在事务里调用，否则锁立即释放。
     *
     * @param fileId 文件管理ID
     * @return 主键行数（0 表示需求不存在）
     */
    int lockRowByFileId(@Param("fileId") String fileId);

    /**
     * 查询文件管理列表
     * 
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    List<FileManage> selectFileManageList(FileManage fileManage);

    /**
     * 查询需求中心列表（扁平分页，不含文件夹）；
     * 可见状态集合与数据范围由 Service 层经 {@code params.statusList} / {@code params.onlyMine} 注入。
     *
     * @param fileManage 查询条件
     * @return 需求集合
     */
    /**
     * 审核中心列表：查与当前审核人员相关的需求，不做状态可见性过滤。
     * <p>
     * 通过 {@code params.auditTab} 区分：{@code pending} 待审核 / {@code checked} 我审核过的 / {@code assigned} 我派发的。
     *
     * @param fileManage 查询条件（需设 params.auditTab、params.currentUser）
     * @return 需求集合
     */
    List<FileManage> selectAuditCenterList(FileManage fileManage);

    /** 待派发 · 普通需求表（不含组合成员，且当前版本未派发过） */
    List<FileManage> selectAssignableFiles(FileManage fileManage);

    /** 待派发 · 组合行（字段已对齐 selectFileManageVo 的列序） */
    List<FileManage> selectAssignableCombos(FileManage fileManage);


    /**
     * 我的提交：查本人上传的需求（扁平分页，不含文件夹，不做状态可见性过滤）。
     * <p>
     * 数据范围由 Service 层注入：{@code params.onlyMine}、{@code params.statusList}。
     *
     * @param fileManage 查询条件
     * @return 需求集合
     */
    List<FileManage> selectMySubmitList(FileManage fileManage);

    /**
     * 首页统计：提交方（商务 / 技术）视角，仅统计本人上传的需求，按最新版本状态计数。
     * <p>
     * {@code auditing} 最新版本 = 10；{@code rejected} = 20；
     * {@code archived} ∈ 30/40/50（合并呈现）；{@code finished} = 60。
     *
     * @param fileManage 查询条件（需设 params.onlyMine）
     * @return 统计结果（auditing / rejected / archived / finished）
     */
    Map<String, Object> countSubmitterSummary(FileManage fileManage);

    /**
     * 首页统计：审核方视角（全局待办池，不限本人），按最新版本状态计数。
     * <p>
     * {@code pending} 待审核 —— 最新版本 = 10；
     * {@code toAssign} 待派发 —— 文件级 = 40 且 最新版本 = 40，且当前版本无组级派发记录。
     *
     * @return 统计结果
     */
    Map<String, Object> countAuditorSummary();

    /**
     * 查询当天已生成的最大需求编号（用于归档时递增序号）
     *
     * @param prefix 编号前缀，如 {@code REQ-20260915-}
     * @return 最大编号；当天尚无编号时返回 null
     */
    String selectMaxReqCode(String prefix);

    /**
     * 按「原始文件名前缀」找同系列文档 —— 归档时自动定位目录用。
     * <p>
     * 只比较当前版本的原始展示名（{@code sys_file_version.original_name}）。
     *
     * @param prefix        文件名前缀（不含版本号部分）
     * @param excludeFileId 排除的文件ID（通常是被归档那个自身）
     * @return 匹配到的文件（含 current_path / project_name，供自动填路径用）
     */
    List<FileManage> selectByOriginalNamePrefix(@Param("prefix") String prefix,
                                                @Param("excludeFileId") String excludeFileId);

    /**
     * 按「原始文件名前缀」查同系列文件 —— 流程发起页的同系列展示与版本查重用。
     * <p>
     * 与 {@link #selectByOriginalNamePrefix} 的差别：不限制 audit_status；
     * {@code createBy} 非空时只返回本人的；按创建时间倒序返回。
     *
     * @param prefix   文件名前缀（不含版本号部分，由 extractNamePrefix 截出）
     * @param createBy 上传人（null / 空 = 不限）
     * @return 同系列文件（含 current_version_original_name，供解析版本号用）
     */
    List<FileManage> selectSeriesByOriginalNamePrefix(@Param("prefix") String prefix,
                                                      @Param("createBy") String createBy);

    /**
     * 已归档需求表的替换候选（按文件名模糊匹配）。
     * <p>
     * 用 {@code charindex} 而不是 LIKE：文件名里的 {@code _ % [} 在 LIKE 中是通配符，
     * 会把「外包」与「外包_送检」误当成同一个系列。
     *
     * @param keyword 关键词；为空时返回最近更新的若干条供直接浏览
     * @param limit   返回条数上限
     * @return 候选（含当前版本的 original_name 与 version_number）
     */
    List<FileManage> selectReplaceCandidates(@Param("keyword") String keyword,
                                             @Param("limit") int limit);

    /**
     * 列出某个目录下的文件 —— 归档时选「并入需求」的候选（直接按 parentId 查，不过滤 req_code）。
     *
     * @param parentId 目录ID
     * @return 该目录下的文件（含需求名；req_code 可能为空）
     */
    List<FileManage> selectArchivedFilesByParentId(@Param("parentId") String parentId);

    /**
     * 全部目录（只含文件夹），供归档时选「目标路径」用；不分页、不带状态过滤。
     *
     * @return 目录列表（含 root 的直接子目录）
     */
    List<FileManage> selectAllFolders();

    /**
     * 写入需求编号
     *
     * @param fileId  需求ID
     * @param reqCode 需求编号（REQ-yyyyMMdd-0001）
     * @return 结果
     */
    int updateReqCode(@org.apache.ibatis.annotations.Param("fileId") String fileId,
                      @org.apache.ibatis.annotations.Param("reqCode") String reqCode);

    /**
     * 新增文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    int insertFileManage(FileManage fileManage);

    /**
     * 修改文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    int updateFileManage(FileManage fileManage);

    /**
     * 删除文件管理
     * 
     * @param fileId 文件管理ID
     * @return 结果
     */
    int deleteFileManageById(String fileId);

    /**
     * 批量删除文件管理
     * 
     * @param fileIds 需要删除的数据ID
     * @return 结果
     */
    int deleteFileManageByIds(String[] fileIds);

    /*
     * 根据项目ID查询文件列表
     * 
     * @param projectId 项目ID
     * @return 文件列表
     */

    /**
     * 作废文件
     * 
     * @param fileIds 需要作废的文件ID
     * @return 结果
     */
    int invalidFileByIds(String[] fileIds);

    /**
     * 恢复文件（取消作废）
     * 
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    int restoreFileByIds(String[] fileIds);

    /**
     * 按当前状态 CAS 更新需求流转状态（并发安全：仅当库中状态与期望值一致时才更新）
     *
     * @param fileId     文件ID
     * @param fromStatus 期望的当前状态
     * @param toStatus   目标状态
     * @return 影响行数；0 表示状态已被并发修改
     */
    int updateAuditStatusCas(@Param("fileId") String fileId,
                             @Param("fromStatus") String fromStatus,
                             @Param("toStatus") String toStatus);

    /**
     * 根据路径和名称查询目录
     * 
     * @param fileManage 文件管理
     * @return 文件管理
     */
    FileManage selectDirectoryByPathAndName(FileManage fileManage);

    /**
     * 根据父目录ID和文件名精确查询文件/文件夹（用于移动同名冲突检测）
     *
     * @param parentId 父目录ID
     * @param fileName 文件名
     * @return 文件管理集合
     */
    List<FileManage> selectFileManageByParentIdAndFileName(@Param("parentId") String parentId, @Param("fileName") String fileName);

    /**
     * 查询当前目录所有子孙（不带筛选条件，按 current_path 前缀匹配，用于搜索态内存剪枝）
     *
     * @param fileManage 含 params.parentPath 的查询对象
     * @return 所有子孙集合（平铺）
     */
    List<FileManage> selectFileManageDescendants(FileManage fileManage);

    /**
     * 文件夹改路径：换父目录并更新自身路径。
     *
     * @param folderId   文件夹 ID
     * @param parentId   新父目录 ID
     * @param currentPath 新路径（含自身名、尾斜杠）
     * @param updateBy   操作人
     * @return 更新行数
     */
    int updateFolderLocation(@Param("folderId") String folderId,
                             @Param("parentId") String parentId,
                             @Param("currentPath") String currentPath,
                             @Param("updateBy") String updateBy);

    /**
     * 文件夹改路径：批量替换子孙的 current_path 前缀。
     *
     * @param oldPrefix 原路径前缀（含尾斜杠）
     * @param newPrefix 新路径前缀（含尾斜杠）
     * @return 更新行数
     */
    int updateDescendantPaths(@Param("oldPrefix") String oldPrefix,
                              @Param("newPrefix") String newPrefix);

    /**
     * 某目录下是否已有同名文件夹（排除自身）。
     *
     * @param parentId       父目录 ID
     * @param fileName       文件夹名
     * @param excludeFolderId 需排除的文件夹 ID
     * @return 命中数
     */
    int countFolderByNameAndParent(@Param("parentId") String parentId,
                                   @Param("fileName") String fileName,
                                   @Param("excludeFolderId") String excludeFolderId);

    /**
     * 取归档信息区块要的六项。
     */
    Map<String, Object> selectArchiveInfo(@Param("fileId") String fileId);

    /**
     * 把最新版本的审核状态同步成文件级的新状态。
     * <p>
     * 「最新版本」的口径：按 {@code create_time} 倒序、跳过已作废（{@code delete_flag='1'}）。
     *
     * @param fileId   需求ID
     * @param toStatus 目标状态（与文件级同步后的值）
     * @return 影响行数
     */
    int updateLatestVersionAuditStatus(@Param("fileId") String fileId,
                                       @Param("toStatus") String toStatus);
}
