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
    public FileManage selectFileManageById(String fileId);

    /**
     * 把需求行**锁住**（SQL Server 的 UPDLOCK）。
     * <p>
     * 2026-09-29 加：自动收口是「先判定、再推进」，两个组的派发人员同时关线时，
     * 双方都可能读到对方还没关，于是**谁都不推进**，需求卡在 50。
     * 收口前先取这把行锁，把并发的两个请求串行化。
     * <p>
     * ⚠ 必须在事务里调用（调用方都带 {@code @Transactional}），否则锁立即释放。
     *
     * @param fileId 文件管理ID
     * @return 主键行数（0 表示需求不存在）
     */
    public int lockRowByFileId(@Param("fileId") String fileId);

    /**
     * 查询文件管理列表
     * 
     * @param fileManage 文件管理
     * @return 文件管理集合
     */
    public List<FileManage> selectFileManageList(FileManage fileManage);

    /**
     * 查询需求中心列表（扁平分页，不含文件夹）
     * <p>
     * 可见状态集合与数据范围由 Service 层按登录角色解析后经 {@code params} 注入：
     * {@code statusList}（本次允许的状态集合）、{@code onlyMine}（仅本人上传时传登录名）。
     *
     * @param fileManage 查询条件
     * @return 需求集合
     */
    /**
     * 审核中心列表：查与当前审核人员相关的需求
     * <p>
     * 通过 {@code params.auditTab} 区分：
     * {@code pending} 待审核 / {@code checked} 我审核过的 / {@code assigned} 我派发的。
     * 与需求中心不同：本查询不做状态可见性过滤，审核能看到相关需求的全部状态。
     *
     * @param fileManage 查询条件（需设 params.auditTab、params.currentUser）
     * @return 需求集合
     */
    public List<FileManage> selectAuditCenterList(FileManage fileManage);


    /**
     * 我的提交：查「本人上传」的需求（扁平分页，不含文件夹）
     * <p>
     * 与需求中心的区别：<b>不做状态可见性过滤</b>，本人能看到自己需求的全部状态
     * （含 40 已归档）—— 这正是本页面存在的理由：商务在需求中心看不到已归档池，
     * 但对自己的提交物应当一览无余。
     * <p>
     * 数据范围由 Service 层注入：{@code params.onlyMine}（登录名；管理员不注入即看全部）、
     * {@code params.statusList}（本次筛选的状态；不传表示全部）。
     *
     * @param fileManage 查询条件
     * @return 需求集合
     */
    public List<FileManage> selectMySubmitList(FileManage fileManage);

    /**
     * 首页统计：提交方（商务 / 技术）视角
     * <p>
     * 仅统计本人上传的需求。
     * <p>
     * <b>过渡期</b>：四类口径一律按**最新版本**状态统计，不再看文件级
     * （一个需求可挂多个版本，文件级只能表达一个）。
     * <ul>
     *     <li>{@code auditing} 审核中 —— 最新版本 = 10</li>
     *     <li>{@code rejected} 已驳回 —— 最新版本 = 20</li>
     *     <li>{@code archived} 已归档 —— 最新版本 ∈ 30/40/50。
     *         <b>三者在提交方视角下无区别</b>，合并呈现（用户 2026-09-16 确认）</li>
     *     <li>{@code finished} 已完成 —— 最新版本 = 60</li>
     * </ul>
     *
     * @param fileManage 查询条件（需设 params.onlyMine）
     * @return 统计结果（auditing / rejected / archived / finished）
     */
    public Map<String, Object> countSubmitterSummary(FileManage fileManage);

    /**
     * 首页统计：审核方视角（全局待办池，不限本人）
     * <p>
     * 同样按最新版本状态统计：
     * <ul>
     *     <li>{@code pending} 待审核 —— 最新版本 = 10</li>
     *     <li>{@code toAssign} 待派发 —— 文件级 = 40 且 最新版本 = 40
     *         （两个条件都要，与审核中心同口径）</li>
     * </ul>
     * 2026-09-30：{@code toArchive}（待归档）已删除 —— 首页与审核中心都早已不展示它。
     *
     * @return 统计结果
     */
    public Map<String, Object> countAuditorSummary();

    /**
     * 查询当天已生成的最大需求编号（用于归档时递增序号）
     *
     * @param prefix 编号前缀，如 {@code REQ-20260915-}
     * @return 最大编号；当天尚无编号时返回 null
     */
    public String selectMaxReqCode(String prefix);

    /**
     * 按「原始文件名前缀」找同系列文档 —— 归档时自动定位目录用。
     * <p>
     * 前缀由文件名中**最后一个「V/v + 数字」之前**的部分截出，
     * 例如 {@code ...（自建）V1.1.docx → ...（自建）}。
     * 只比较**当前版本**的原始展示名（{@code sys_file_version.original_name}）——
     * 那才是用户看到的名字；主表的 file_name 会被改名等操作影响。
     *
     * @param prefix        文件名前缀（不含版本号部分）
     * @param excludeFileId 排除的文件ID（通常是被归档那个自身）
     * @return 匹配到的文件（含 current_path / project_name，供自动填路径用）
     */
    public List<FileManage> selectByOriginalNamePrefix(@Param("prefix") String prefix,
                                                       @Param("excludeFileId") String excludeFileId);

    /**
     * 按「原始文件名前缀」查同系列文件 —— 流程发起页的「以前上传过的相关文件」与版本查重用。
     * <p>
     * 与 {@link #selectByOriginalNamePrefix} 的三点差别（那个是归档填路径专用，不动它）：
     * <ul>
     *   <li><b>不限制 audit_status</b>：那边只认已归档（大于等于 40），
     *       于是「正在审核中」的同系列版本反而看不见 —— 而那恰恰是最该提醒用户的情况；</li>
     *   <li>加了 {@code createBy} 过滤：传 null / 空串时不限人（用于查重），
     *       传登录名时只返回本人的（用于展示）；</li>
     *   <li>按创建时间倒序返回，不排除任何文件。</li>
     * </ul>
     *
     * @param prefix   文件名前缀（不含版本号部分，由 extractNamePrefix 截出）
     * @param createBy 上传人（null / 空 = 不限）
     * @return 同系列文件（含 current_version_original_name，供解析版本号用）
     */
    public List<FileManage> selectSeriesByOriginalNamePrefix(@Param("prefix") String prefix,
                                                             @Param("createBy") String createBy);

    /**
     * 列出某个目录下的文件 —— 归档时选「并入需求」的候选。
     * <p>
     * 不复用 {@code selectFileManageList}：那条路会先过 {@code resolveParentId}
     * （只认 params.parentPath）再过 {@code minAuditStatus}（看的是 sf.audit_status，
     * 而过渡期起状态以版本级为准）。两个前置条件都不是本场景需要的，
     * 而它们都把“为什么查不到”变成了黑盒。这里直接按 parentId 查。
     * <p>
     * **不过滤 req_code**（2026-09-18 改）：过渡期许多旧数据是直接上传的、
     * 没有需求编号，之前把它们藏掉，结果列表看上去总是空的。
     * 现在全部返回，编号为空时前端显示「---」。
     *
     * @param parentId 目录ID
     * @return 该目录下的文件（含需求名；req_code 可能为空）
     */
    public List<FileManage> selectArchivedFilesByParentId(@Param("parentId") String parentId);

    /**
     * 全部目录（只含文件夹）。
     * <p>
     * 供归档时选「目标路径」用：前端要把它组装成树并支持全局模糊搜索，
     * 所以不分页、不带状态过滤 —— 分页会使搜索只能碰到当前页的目录。
     * 只取组装树所需的 4 列，不 join 版本表（那是列表页才需要的开销）。
     *
     * @return 目录列表（含 root 的直接子目录）
     */
    public List<FileManage> selectAllFolders();

    /**
     * 写入需求编号
     *
     * @param fileId  需求ID
     * @param reqCode 需求编号（REQ-yyyyMMdd-0001）
     * @return 结果
     */
    public int updateReqCode(@org.apache.ibatis.annotations.Param("fileId") String fileId,
                             @org.apache.ibatis.annotations.Param("reqCode") String reqCode);

    /**
     * 新增文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int insertFileManage(FileManage fileManage);

    /**
     * 修改文件管理
     * 
     * @param fileManage 文件管理
     * @return 结果
     */
    public int updateFileManage(FileManage fileManage);

    /**
     * 删除文件管理
     * 
     * @param fileId 文件管理ID
     * @return 结果
     */
    public int deleteFileManageById(String fileId);

    /**
     * 批量删除文件管理
     * 
     * @param fileIds 需要删除的数据ID
     * @return 结果
     */
    public int deleteFileManageByIds(String[] fileIds);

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
    public int invalidFileByIds(String[] fileIds);

    /**
     * 恢复文件（取消作废）
     * 
     * @param fileIds 需要恢复的文件ID
     * @return 结果
     */
    public int restoreFileByIds(String[] fileIds);

    /**
     * 按当前状态 CAS 更新需求流转状态（并发安全：仅当库中状态与期望值一致时才更新）
     *
     * @param fileId     文件ID
     * @param fromStatus 期望的当前状态
     * @param toStatus   目标状态
     * @return 影响行数；0 表示状态已被并发修改
     */
    public int updateAuditStatusCas(@Param("fileId") String fileId,
                                    @Param("fromStatus") String fromStatus,
                                    @Param("toStatus") String toStatus);

    /**
     * 增加下载次数
     * 
     * @param fileId 文件ID
     * @return 结果
     */
    public int incrementDownloadCount(String fileId);
    
    /**
     * 根据路径和名称查询目录
     * 
     * @param fileManage 文件管理
     * @return 文件管理
     */
    public FileManage selectDirectoryByPathAndName(FileManage fileManage);

    List<FileManage> selectFileManageListByParam(FileManage dirQuery);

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
     * S7 归档信息区块（2026-09-22）：一次取齐提交页区块 3 要的六项。
     */
    Map<String, Object> selectArchiveInfo(@Param("fileId") String fileId);

    /**
     * T28 补丁（2026-09-23）：把**最新版本**的审核状态同步成文件级的新状态。
     * <p>
     * 背景：{@code sys_file_version.audit_status}（版本级）与
     * {@code sys_file.audit_status}（文件级）是两级状态，而列表与首页统计
     * 一律按**最新版本**筛选（见 {@code latestVersionStatus}）。
     * 审核与归档在各自服务里已双写，但其余流转（RESUBMIT / ASSIGN / FINISH /
     * REWORK）只经 changeStatus 改文件级 —— 于是 RESUBMIT 之后文件级是 10、
     * 版本级仍是 20，表现为「重新提交后仍列在已驳回池里」。
     * <p>
     * 「最新版本」的口径必须与读取端一致：按 {@code create_time} 倒序、
     * 跳过已作废（{@code delete_flag='1'}）—— 否则同步的那一行和列表读到的
     * 那一行可能不是同一个版本。
     *
     * @param fileId   需求ID
     * @param toStatus 目标状态（与文件级同步后的值）
     * @return 影响行数
     */
    int updateLatestVersionAuditStatus(@Param("fileId") String fileId,
                                       @Param("toStatus") String toStatus);
}
