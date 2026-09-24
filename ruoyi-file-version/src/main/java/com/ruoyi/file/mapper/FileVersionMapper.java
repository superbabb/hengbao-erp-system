package com.ruoyi.file.mapper;


import com.ruoyi.file.domain.FileVersion;
import org.apache.ibatis.annotations.Param;
import java.util.List;

/**
 * 文件版本Mapper接口
 * 
 * @author ruoyi
 */
public interface FileVersionMapper {
    /**
     * 查询文件版本
     * 
     * @param versionId 文件版本ID
     * @return 文件版本
     */
    public FileVersion selectFileVersionById(String versionId);

    /**
     * 统计某需求下处于「待审核」的版本数
     * 已作废的版本不计入。
     *
     * @param fileId 文件ID
     * @return 待审核版本数
     */
    public int countPendingVersionByFileId(@Param("fileId") String fileId);

    /**
     * 查询文件版本列表
     * 
     * @param fileVersion 文件版本
     * @return 文件版本集合
     */
    public List<FileVersion> selectFileVersionList(FileVersion fileVersion);

    /**
     * 新增文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    public int insertFileVersion(FileVersion fileVersion);

    /**
     * 修改文件版本
     * 
     * @param fileVersion 文件版本
     * @return 结果
     */
    public int updateFileVersion(FileVersion fileVersion);

    /**
     * 替换需求附件时更新当前版本的文件信息（文件名、原始名、路径、大小）
     * <p>
     * 与 {@link #updateFileVersion} 分开：后者的 set 子句不含文件名与原始名，
     * 直接扩展它会影响现有调用方。
     *
     * @param version 版本信息（需含 versionId）
     * @return 结果
     */
    public int updateVersionFileInfo(FileVersion version);

    /**
     * 删除文件版本
     * 
     * @param versionId 文件版本ID
     * @return 结果
     */
    public int deleteFileVersionById(String versionId);

    /**
     * 批量删除文件版本
     * 
     * @param versionIds 需要删除的数据ID
     * @return 结果
     */
    public int deleteFileVersionByIds(String[] versionIds);

    /**
     * 根据文件ID查询版本列表
     * 
     * @param fileId 文件ID
     * @return 版本列表
     */
    public List<FileVersion> selectFileVersionByFileId(String fileId);

    /**
     * 根据文件ID删除所有版本
     * 
     * @param fileId 文件ID
     * @return 结果
     */
    public int deleteFileVersionByFileId(String fileId);

    /**
     * 把版本改挂到另一个需求下（方案 A：并入已有需求）。
     * <p>
     * 同时重排版本号：目标需求的版本号是独立递增的，直接沿用新文件那边的
     * “版本1”会与目标需求已有的版本号撞车。同时置为当前版本。
     *
     * @param versionId     版本ID
     * @param fileId        目标需求ID
     * @param versionNumber 重排后的版本号
     * @return 影响行数
     */
    public int reassignVersionToFile(@Param("versionId") String versionId,
                                     @Param("fileId") String fileId,
                                     @Param("versionNumber") String versionNumber);

    /**
     * 更新文件的所有版本为非当前版本
     * 
     * @param fileId 文件ID
     * @return 结果
     */
    public int updateFileVersionToNonCurrent(String fileId);

    /** 查询文件的当前版本
     * 
     * @param fileId 文件ID
     * @return 当前版本
     */
    public FileVersion selectCurrentVersionByFileId(String fileId);

    /**
     * 2026-09-24：查该需求下是否已有同名版本（忽略大小写）。
     * <p>
     * 归档「并入已有需求」时用它拦重复上传：返回命中的 original_name，无则 null。
     * 已作废（delete_flag=1）的版本也纳入比对，防止「删了再传」绕过。
     */
    public String findDuplicateOriginalName(@Param("fileId") String fileId,
                                            @Param("originalName") String originalName);

    /**
     * 查询文件**待审核**的版本列表（T28：已归档需求提交的新版本）
     * <p>
     * 同一需求同时最多只有一个待审核版本；返回 List 是为了在 XML 里
     * 复用公共列片段（无法在 include 前插 top 1），调用方取第一条即可。
     *
     * @param fileId 文件ID
     * @return 待审核版本列表（按创建时间倒序）
     */
    public List<FileVersion> selectPendingVersionListByFileId(String fileId);

    /**
     * 查询**审核通过待归档**的版本列表（T28）
     *
     * @param fileId 文件ID
     * @return 状态为 30 的版本列表（按创建时间倒序）
     */
    public List<FileVersion> selectPassedVersionListByFileId(String fileId);

    /**
     * 更新版本的审核状态（仅改 audit_status）
     *
     * @param versionId   版本ID
     * @param auditStatus 目标状态（10/20/30/40）
     * @return 结果
     */
    public int updateVersionAuditStatus(@Param("versionId") String versionId,
                                        @Param("auditStatus") String auditStatus);

    /**
     * 将指定版本设为当前版本，并把同文件的其它版本取消当前
     *
     * @param versionId 版本ID
     * @param fileId    文件ID
     * @return 结果
     */
    public int setVersionCurrent(@Param("versionId") String versionId,
                                 @Param("fileId") String fileId);

    /**
     * 根据文件ID统计版本数量
     * 
     * @param fileId 文件ID
     * @return 版本数量
     */
    public int countVersionsByFileId(String fileId);

    /**
     * 根据文件ID查询最大版本号
     * 
     * @param fileId 文件ID
     * @return 最大版本号
     */
    public String getMaxVersionNumberByFileId(String fileId);

    /**
     * 作废文件版本
     * 
     * @param versionIds 需要作废的文件版本ID
     * @return 结果
     */
    public int invalidFileVersionByIds(String[] versionIds);

    /**
     * 恢复文件版本（取消作废）
     * 
     * @param versionIds 需要恢复的文件版本ID
     * @return 结果
     */
    public int restoreFileVersionByIds(String[] versionIds);

    /**
     * 增加下载次数
     * 
     * @param versionId 版本ID
     * @return 结果
     */
    public int incrementDownloadCount(String versionId);
}
