package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileManage;
import org.apache.ibatis.annotations.Param;
import java.util.List;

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
    public List<FileManage> selectReqList(FileManage fileManage);

    /**
     * 查询当天已生成的最大需求编号（用于归档时递增序号）
     *
     * @param prefix 编号前缀，如 {@code REQ-20260915-}
     * @return 最大编号；当天尚无编号时返回 null
     */
    public String selectMaxReqCode(String prefix);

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
}
