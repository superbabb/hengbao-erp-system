package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysFileCheck;

import java.util.List;

/**
 * 需求审核记录 Mapper
 *
 * @author ruoyi
 */
public interface SysFileCheckMapper
{
    /**
     * 新增一条审核记录（一轮一行，不覆盖历史）
     *
     * @param check 审核记录
     * @return 结果
     */
    int insertCheck(SysFileCheck check);

    /**
     * 查询某需求的全部审核记录（按审核时间正序，用于详情页时间线）
     *
     * @param fileId 文件ID
     * @return 审核记录集合
     */
    List<SysFileCheck> selectByFileId(String fileId);

    /**
     * 查询某需求最新一条审核记录（用于列表页展示审核人 / 审核时间）
     *
     * @param fileId 文件ID
     * @return 审核记录；无记录返回 null
     */
    SysFileCheck selectLatestByFileId(String fileId);
}
