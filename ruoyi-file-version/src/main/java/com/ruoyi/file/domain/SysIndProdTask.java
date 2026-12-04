package com.ruoyi.file.domain;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 工业化单与开发任务的关联 sys_ind_prod_task
 * <p>
 * 一个任务只挂一个工业化单；一个工业化单可挂多个任务（返工、重派）。
 *
 * @author ruoyi
 */
@Data
public class SysIndProdTask implements Serializable
{
    private static final long serialVersionUID = 1L;

    private String id;

    /** 工业化单 sys_ind_param.param_id */
    private String paramId;

    /** 开发任务 sys_dev_task.task_id */
    private Long taskId;

    /** 建单时的数据类型，决定末端工序 */
    private String dataType;

    private String createBy;

    private Date createTime;
}
