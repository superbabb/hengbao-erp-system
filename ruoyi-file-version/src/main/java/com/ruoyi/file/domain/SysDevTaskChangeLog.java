package com.ruoyi.file.domain;

import lombok.Data;

import java.util.Date;

/**
 * 任务编辑变更日志 sys_dev_task_change_log
 * <p>
 * 每次编辑任务前存一份快照，供详情页「修改记录」查看改前内容。
 */
@Data
public class SysDevTaskChangeLog
{
    private Long logId;

    private Long taskId;

    /** 变更前的任务编号（冗余） */
    private String taskNo;

    /** 变更类型：edit */
    private String changeType;

    /** 变更前的任务快照（JSON） */
    private String beforeJson;

    /** 变更后的任务快照（JSON） */
    private String afterJson;

    private String changedBy;

    private Date changedTime;
}
