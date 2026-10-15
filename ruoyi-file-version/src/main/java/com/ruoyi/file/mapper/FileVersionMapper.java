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
     * 统计某需求下处于「待审核」的版本数（不含已作废的版本）。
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
     * 替换需求附件时更新当前版本的文件信息（文件名、原始名、路径、大小）。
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
     * 把版本改挂到另一个需求下（并入已有需求），并按目标需求重排版本号、置为当前版本。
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
     * 查该需求下是否已有同名版本（忽略大小写，含已作废版本）；无则返回 null。
     *
     * @param fileId       文件ID
     * @param originalName 原始文件名
     * @return 命中的 original_name；无则 null
     */
    public String findDuplicateOriginalName(@Param("fileId") String fileId,
                                            @Param("originalName") String originalName);

    /**
     * 查询文件待审核的版本列表。
     * <p>
     * 同一需求同时最多只有一个待审核版本；返回 List 是为了在 XML 里复用公共列片段。
     *
     * @param fileId 文件ID
     * @return 待审核版本列表（按创建时间倒序）
     */
    public List<FileVersion> selectPendingVersionListByFileId(String fileId);

    /**
     * 查询审核通过待归档的版本列表。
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
