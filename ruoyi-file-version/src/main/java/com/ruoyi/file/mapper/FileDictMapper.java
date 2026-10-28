package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileDict;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 文件标签关联Mapper接口
 *
 * @author ruoyi
 */
public interface FileDictMapper
{
    /**
     * 新增文件标签关联
     *
     * @param fileDict 文件标签关联
     * @return 结果
     */
    public int insertFileDict(FileDict fileDict);

    /**
     * 批量新增文件标签关联
     *
     * @param list 文件标签关联列表
     * @return 结果
     */
    public int batchInsertFileDict(List<FileDict> list);

    /**
     * 根据文件ID删除全部标签关联
     *
     * @param fileId 文件ID
     * @return 结果
     */
    public int deleteFileDictByFileId(String fileId);

    /**
     * 根据文件ID删除“文件级”标签关联（仅 version_id IS NULL，不影响版本级标签）
     *
     * @param fileId 文件ID
     * @return 结果
     */
    public int deleteFileLevelDictByFileId(String fileId);

    /**
     * 根据文件ID查询标签值列表（仅文件级：version_id IS NULL，作为兼容/兜底）
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    public List<String> selectDictValuesByFileId(String fileId);

    /**
     * 根据版本ID查询标签值列表（版本级）
     *
     * @param versionId 版本ID
     * @return 标签值列表
     */
    public List<String> selectDictValuesByVersionId(String versionId);

    /**
     * 查询文件当前版本的“有效标签”：当前版本有版本级标签则用版本级，否则回退文件级
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    public List<String> selectEffectiveTagsByFileId(String fileId);

    /**
     * 批量查询多个文件当前版本的“有效标签”（语义同 selectEffectiveTagsByFileId，一次 IN 查询）。
     * 用于列表/搜索场景按批回填标签，避免逐文件查询造成的 N+1。
     *
     * @param fileIds 文件ID集合（调用方需自行分批，SQL Server 单语句参数上限 2100）
     * @return 每行含 fileId + dictValue
     */
    public List<FileDict> selectEffectiveTagsByFileIds(@Param("fileIds") List<String> fileIds);

    /**
     * 根据版本ID删除全部标签关联
     *
     * @param versionId 版本ID
     * @return 结果
     */
    public int deleteFileDictByVersionId(String versionId);

    /**
     * 按标签值删除“文件级”标签关联（仅 version_id IS NULL）
     *
     * @param fileId     文件ID
     * @param dictValues 标签值集合
     * @return 结果
     */
    public int deleteFileLevelDictByValues(@Param("fileId") String fileId,
                                          @Param("dictValues") List<String> dictValues);

    /**
     * 按标签值删除某版本的标签关联
     *
     * @param versionId  版本ID
     * @param dictValues 标签值集合
     * @return 结果
     */
    public int deleteVersionDictByValues(@Param("versionId") String versionId,
                                         @Param("dictValues") List<String> dictValues);
}
