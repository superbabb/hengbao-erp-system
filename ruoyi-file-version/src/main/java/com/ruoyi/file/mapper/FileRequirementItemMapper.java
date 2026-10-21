package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileRequirementItem;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 需求条目数据层。
 */
public interface FileRequirementItemMapper
{
    /** 删除某需求表的全部条目（重新派发时整表覆盖） */
    int deleteByFileId(@Param("fileId") String fileId);

    /** 批量插入 */
    int batchInsert(@Param("list") List<FileRequirementItem> items);

    /**
     * 按项目聚合：该项目下所有需求表的条目，按表内序号排列。
     * 序号会跨表重复，调用方需自行重新编号。
     */
    List<FileRequirementItem> selectByProjectId(@Param("projectId") String projectId);

    /** 某需求表的条目数 */
    int countByFileId(@Param("fileId") String fileId);

    /** 某需求表的条目，按序号排列（临时派单时预填编辑器用） */
    List<FileRequirementItem> selectByFileId(@Param("fileId") String fileId);
}
