package com.ruoyi.file.domain.vo;

import com.ruoyi.file.domain.SysProject;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * 项目候选（派发页面模糊检索用）
 * <p>
 * C-b（2026-10-13）：项目允许重名，派发时命中多个同名项目必须能区分。
 * 区分用的旁证**不额外存字段**，都由现成数据拼出来：
 * 已挂需求表数 + 最近派发时间。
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
     * 项目状态（派生，非存储列）。
     * <p>
     * 口径与 {@code selectProjectStatus} 一致：全部 60 → '60'；
     * 最落后（NULL 按 '40' 参与比较）已在 50/60 → '50'；否则取最落后的原状态。
     * <p>
     * 项目下无表时为 {@code null}。
     */
    private String projectStatus;

    /**
     * 该项目「最近一个任务」的项目类型。
     * <p>
     * 2026-10-15：派发页面选定已有项目时，用它自动回填表单（避免重名项目选错）。
     * 这三个字段**不在 sys_project 表**（表只有 id/name/remark/审计列），
     * 而是从该项目名下的任务带出来的 —— 项目类型/分类/施工单号本就是任务的属性。
     * <p>
     * 项目下无任务（尚未派发过）时为 null。
     */
    private String projectType;

    /** 该项目「最近一个任务」的分类（决定任务编号前缀 QS/DS） */
    private String category;

    /** 该项目「最近一个任务」的施工单号 */
    private String orderNo;
}
