package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileDict;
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
     * 根据文件ID查询标签值列表
     *
     * @param fileId 文件ID
     * @return 标签值列表
     */
    public List<String> selectDictValuesByFileId(String fileId);
}
