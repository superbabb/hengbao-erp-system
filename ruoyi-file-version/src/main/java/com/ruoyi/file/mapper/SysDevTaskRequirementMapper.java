package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysDevTaskRequirement;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 任务级需求条目数据层（「无需求表建任务」时手工填写的开发需求列表）。
 */
public interface SysDevTaskRequirementMapper
{
    /** 删除某任务的全部条目（重新派发时整表覆盖） */
    int deleteByTaskId(@Param("taskId") Long taskId);

    /** 批量插入 */
    int batchInsert(@Param("list") List<SysDevTaskRequirement> items);

    /** 某任务的条目，按序号升序 */
    List<SysDevTaskRequirement> selectByTaskId(@Param("taskId") Long taskId);

    /** 某任务的条目数 */
    int countByTaskId(@Param("taskId") Long taskId);
}
