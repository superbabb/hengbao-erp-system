package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileDevProcess;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 开发过程记录 Mapper
 *
 * @author ruoyi
 */
public interface FileDevProcessMapper
{
    /**
     * 批量写入过程记录（派人时按线路模板一次性生成）
     *
     * @param list 过程记录集合
     * @return 影响行数
     */
    int batchInsertFileDevProcess(@Param("list") List<FileDevProcess> list);

    /**
     * 按需求ID查询全部过程（按线路、序号排序）
     *
     * @param fileId 需求ID
     * @return 过程记录集合
     */
    List<FileDevProcess> selectByFileId(String fileId);

    /**
     * 按派发记录ID查询过程
     *
     * @param assignId 派发记录ID
     * @return 过程记录集合
     */
    List<FileDevProcess> selectByAssignId(String assignId);

    /**
     * 按主键查询
     *
     * @param processId 过程ID
     * @return 过程记录
     */
    FileDevProcess selectByProcessId(String processId);

    /**
     * 统计某需求下未完成（status != '2'）的过程数量
     * <p>
     * 用于整单完成判定：为 0 时主线可由 50 开发中 → 60 已完成。
     *
     * @param fileId 需求ID
     * @return 未完成数量
     */
    int countUnfinishedByFileId(String fileId);

    /**
     * 统计某需求某线路下的过程数量
     *
     * @param fileId   需求ID
     * @param lineType 线路类型
     * @return 过程数量
     */
    int countByFileIdAndLine(@Param("fileId") String fileId, @Param("lineType") String lineType);
}
