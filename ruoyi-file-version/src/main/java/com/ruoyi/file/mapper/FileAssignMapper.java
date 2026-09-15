package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileAssign;

import java.util.List;

/**
 * 派发记录 Mapper
 *
 * @author ruoyi
 */
public interface FileAssignMapper
{
    /**
     * 新增派发记录
     *
     * @param fileAssign 派发记录
     * @return 结果
     */
    int insertFileAssign(FileAssign fileAssign);

    /**
     * 按主键查询
     *
     * @param assignId 派发ID
     * @return 派发记录
     */
    FileAssign selectFileAssignById(String assignId);

    /**
     * 查询派发记录列表
     *
     * @param query 查询条件（fileId / lineType / assignLevel 等）
     * @return 派发记录集合
     */
    List<FileAssign> selectFileAssignList(FileAssign query);

    /**
     * 取某需求某线路下最新的组级派发记录
     *
     * @param query 需设置 fileId 与 lineType
     * @return 组级派发记录；不存在返回 null
     */
    FileAssign selectLatestGroupAssign(FileAssign query);
}
