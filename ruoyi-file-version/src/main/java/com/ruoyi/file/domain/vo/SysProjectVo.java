package com.ruoyi.file.domain.vo;

import com.ruoyi.file.domain.SysProject;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * 项目候选（派发页面模糊检索用）。
 * <p>
 * 项目允许重名，区分用的是派生出来的旁证：已挂需求表数 + 最近派发时间。
 *
 * @author ruoyi
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysProjectVo extends SysProject
{
    private static final long serialVersionUID = 1L;

    /** 该项目下已挂的需求表数 */
    private Integer fileCount;

    /** 该项目下最近一次派发时间（取需求表的更新时间） */
    private Date lastAssignTime;

    /** 该项目下的任务数（项目列表展示用） */
    private Integer taskCount;

    /** 该项目下已完成（60）的需求表数（项目列表展示用） */
    private Integer doneCount;

    /** 该项目下状态缺失（audit_status 为 NULL）的需求表数 */
    private Integer unknownCount;

    /**
     * 项目状态（派生，非存储列），口径见 {@code selectProjectStatus}；项目下无表时为 {@code null}。
     */
    private String projectStatus;

    /**
     * 该项目「最近一个任务」的项目类型，派发页选定已有项目时用它回填表单；无任务时为 null。
     */
    private String projectType;

    /** 该项目「最近一个任务」的分类（决定任务编号前缀 QS/DS） */
    private String category;

    /** 该项目「最近一个任务」的施工单号 */
    private String orderNo;
}
