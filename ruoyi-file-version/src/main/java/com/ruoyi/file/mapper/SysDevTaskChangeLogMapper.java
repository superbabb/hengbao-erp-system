package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysDevTaskChangeLog;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 任务变更日志 Mapper
 */
public interface SysDevTaskChangeLogMapper
{
    /** 追加一条变更日志 */
    int insert(SysDevTaskChangeLog log);

    /** 某任务的变更日志，按时间倒序 */
    List<SysDevTaskChangeLog> selectByTaskId(@Param("taskId") Long taskId);
}
