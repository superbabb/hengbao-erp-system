package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 开发任务台账 sys_dev_task。
 *
 * <pre>
 *   10 待派发   任务已建，尚未指定开发人员
 *   20 进行中   已派人；开发人员尚未提交
 *   30 待结单   开发人员已提交，等一级验收 / 组长关闭
 *   40 已结单   组长确认关闭
 * </pre>
 *
 * 时间字段：{@code realFinishTime} 开发人员点完成的时间；{@code closeTime} 组长关闭时间。
 *
 * @author ruoyi
 */
@Data
public class SysDevTask extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 任务ID（雪花） */
    private Long taskId;

    /**
     * 任务编号，如 {@code DS180907-02}，全局唯一。
     * <p>
     * 生成规则：{@code 前缀 + YYMMDD + "-" + 两位序号}，序号按天递增；
     * 前缀由分类决定 —— 箱盒贴 → {@code QS}，其余 → {@code DS}。可手工覆盖。
     */
    private String taskNo;

    /** 稿号 / 施工单号 */
    private String orderNo;

    /** 项目名称（可模糊搜索、可手工输入） */
    private String projectName;

    /**
     * 项目 ID，指向 {@code sys_project.project_id}；仅系统线任务有值。
     * <p>
     * 与 {@link #projectName} 的关系：那个是展示快照，这个是关联键。
     */
    private String projectId;

    /** 项目类型：A/B/C/D（字典 dev_project_type），**单选、无「其它」** */
    private String projectType;

    /**
     * 分类（字典 dev_task_category）：通讯 COMM / 社保 SOCIAL / 金融 FINANCE /
     * 箱盒贴 BOXLABEL / 其它 OTHER，单选；同时决定任务编号前缀。
     */
    private String category;

    /** 任务下达时间 */
    private Date orderTime;

    /** 期望完成时间（待结单页按它排序、判超时） */
    private Date expectFinishTime;

    /** 调度期望完成时间（历史数据里有，可空） */
    private Date dispatchExpectTime;

    /** 实际完成时间（开发人员点完成/提交的时间） */
    private Date realFinishTime;

    /** 开发人员 */
    private Long developUserId;
    private String developUserName;
    private String developUserNickName;

    /** 任务状态：见类注释的生命周期 */
    private String taskStatus;

   /** 归属组：system_dev（系统组）/ industrial_dev（工业化组） */
  private String groupCode;

  /**
   * 工序编码；与 {@code DevLineEnum} 的工序定义对齐，临时任务留空。
   */
  private String processCode;

  /**
   * 支线：{@code system} / {@code industrial_dev}。
   */
  private String lineType;

  /**
   * 开发人员的执行备注，执行期间可反复修改。
   * <p>
   * 与 {@link #submitRemark} 分开：那个是提交完成时填的。
   */
  private String workerRemark;

    /** 来源需求ID（可空）；临时派单产生的任务不填 */
    private String sourceFileId;

    /** 来源派发记录ID（可空），同一需求重复派发时靠它防重复建任务 */
    private String sourceAssignId;

    /** 所属组合ID（可空）；工业化组按组合派发的任务才有，任务防重按它而非表 */
    private String comboId;

    /** 开发人员接受任务的时间 */
    private Date acceptTime;

    // ---- 提交物与验收 ----

    /** 开发人员上传的成果：物理/相对路径 */
    private String attachPath;

    /** 成果文件名 */
    private String attachName;

    /** 开发人员的提交说明 */
    private String submitRemark;

    /** 一级验收（底层派发人员）：人 */
    private String verifyBy;
    private String verifyName;
    private Date verifyTime;
    private String verifyRemark;

    /** 组长确认关闭：人 */
    private String closeBy;
    private Date closeTime;

    /** 过程描述 / 备注 */
    private String remark;

    /** 删除标记（0 存在 / 1 删除） */
    private String delFlag;

    // ---- 查询辅助（不入库） ----

    /** 列表筛选：只查某些状态（逗号分隔），由 Service 拼成 in 条件 */
    private String statusIn;

    /**
     * 工序清单 —— 非表字段。
     */
    private java.util.List<com.ruoyi.file.domain.FileDevProcess> processes;

    /**
     * 这条支线的工序是否全部完结 —— 非表字段。
     * <p>
     * 判据：支线定义里的每一道工序都有记录且都已完结（'2' 验收通过 / '9' 已作废）。
     */
    private Boolean lineAllDone;

    /**
     * 该任务关联的需求表数（{@code sys_dev_task_file} 行数）—— 非表字段。
     */
    private Integer fileCount;

    /**
     * 最新一道工序的承接人昵称 —— 非表字段。
     * <p>
     * 「最新」指 seq_no 最大、且已派了人（dev_user_id 非空）、且不是「不适用」的那道。
     * 任务级 develop_user_* 只在建任务时写一次，后续派新工序不更新，不能拿来展示。
     */
    private String latestDevNickName;

    /** 最新一道工序的承接人账号，昵称取不到时兜底 —— 非表字段 */
    private String latestDevUserName;

    /**
     * 工业化单的模块（芯片）型号 —— 非表字段。
     * <p>
     * 经工序行上的 param_id 关联 sys_ind_param 取回，仅已建单的工业化任务有值。
     */
    private String chipModel;

    /** 工业化单的数据类型（正式数据 / 测试数据 / 无数据） —— 非表字段 */
    private String indDataType;

    /** 工业化单 ID —— 非表字段，任务挂了单才有值 */
    private String paramId;

    /** 工业化单号 —— 非表字段，任务挂了单才有值 */
    private String industrialCode;

    /** 休眠标记：1 休眠中，其余为正常 */
    private String sleepFlag;

    /** 休眠人 */
    private String sleepBy;

    /** 休眠时间 */
    private Date sleepTime;
}
