package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 开发任务台账 sys_dev_task（第三阶段 S2，2026-09-22）。
 *
 * <h3>它是什么</h3>
 *
 * 系统开发组（以及后续的工业化组）的**任务台账** —— 与「需求」是两条线：
 * 需求管的是"文件从上传到归档的流转"，任务管的是"开发组有哪些活、给谁、什么时候要"。
 *
 * <h3>生命周期</h3>
 *
 * <pre>
 *   10 待派发   任务已建，尚未指定开发人员
 *   20 进行中   已派人；开发人员尚未提交
 *   30 待结单   开发人员已提交（real_finish_time 有值），等一级验收 / 组长关闭
 *   40 已结单   组长确认关闭（close_time 有值）—— 这条线到此结束
 * </pre>
 *
 * 一级验收（底层派发人员）不单独占状态：它通过后任务仍是 30 待结单，
 * 组长关闭才进 40。
 *
 * <h3>时间字段口径</h3>
 *
 * · {@code realFinishTime} —— **开发人员点击"完成/提交"的时间**
 * · {@code closeTime}      —— 组长确认验收（关闭）的时间
 * <p>
 * 所以"任务完成时间取开发者点击完成的时间"直接成立，不需要额外字段。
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
     * 任务编号，如 {@code DS180907-02}。**全局唯一**。
     * <p>
     * 生成规则（S2）：{@code 前缀 + YYMMDD + "-" + 两位序号}，
     * 序号**按天**递增；前缀由分类决定 —— 箱盒贴 → {@code QS}，其余 → {@code DS}。
     * <p>
     * 允许**手工覆盖**：立项书不存在时由用户直接填。
     */
    private String taskNo;

    /** 稿号 / 施工单号。历史数据里可能是「无」这类字面量，原样保留 */
    private String orderNo;

    /** 项目名称（可模糊搜索、可手工输入，不是外键） */
    private String projectName;

    /**
     * 项目 ID（阶段 1 / 2026-10-14）—— 指向 {@code sys_project.project_id}。
     * <p>
     * <b>仅系统线任务有值</b>；工业化线 / 数据组线恒为 null（它们不进项目体系）。
     * 有了它，「按项目查任务」、「按项目倒查需求表」才成立 ——
     * 原先只能绕 {@code source_file_id → sys_file.project_id}，项目与任务之间没有直连。
     * <p>
     * 与 {@link #projectName} 的关系：那个是<b>展示快照</b>（可手工改、可重名），
     * 这个是<b>关联键</b>。两者同时保留：名称给人看，ID 给查。
     */
    private String projectId;

    /** 项目类型：A/B/C/D（字典 dev_project_type），**单选、无「其它」** */
    private String projectType;

    /**
     * 分类（字典 dev_task_category）：通讯 COMM / 社保 SOCIAL / 金融 FINANCE /
     * 箱盒贴 BOXLABEL / 其它 OTHER。**单选**。
     * <p>
     * 它同时决定任务编号的前缀 —— 见 {@link #taskNo}。
     */
    private String category;

    /** 任务下达时间 */
    private Date orderTime;

    /** 期望完成时间（待结单页按它排序、判超时） */
    private Date expectFinishTime;

    /** 调度期望完成时间（历史数据里有，可空） */
    private Date dispatchExpectTime;

    /** 实际完成时间 = **开发人员点击"完成/提交"的时间** */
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
   * 工序编码（S3.5 加）。
   * <p>
   * 一条任务对应**一道工序** —— 靠它与 {@code DevLineEnum} 的工序定义对齐。
   * 临时建的任务若不对应任何工序，留空。
   */
  private String processCode;

  /**
   * 支线（S3.5 加）：{@code system} / {@code industrial_dev} / {@code industrial_test}。
   * <p>
   * 「本线的任务是否都完成」靠它判定 —— 那是线关闭的依据。
   */
  private String lineType;

  /**
   * 开发人员的**执行备注**（S3.5 加），随时可改。
   * <p>
   * 与 {@link #submitRemark} 分开：那个是提交完成时填的（过程留痕，一次），
   * 这个是执行期间的沟通备注（可反复改）。工业化组明确要求"被派发人员页面有备注可写"。
   */
  private String workerRemark;

    /**
     * 来源需求（可空）。
     * <p>
     * 常规派发：审核派到系统组时自动建任务，这里填需求ID；
     * **临时派单产生的任务不填**。
     */
    private String sourceFileId;

    /** 来源派发记录（可空）。**幂等判据** —— 同一需求重复派发到系统组时靠它防重复建任务 */
    private String sourceAssignId;

    /** 开发人员接受任务的时间 */
    private Date acceptTime;

    // ---- 提交物与验收（S1.6 加列） ----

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
     * 工序清单（S3.5 第 2 项 / 2026-09-22）——**不是表字段**。
     * <p>
     * 一任务多工序之后，开发人员要按工序干活：任务本身只是「一条线的交付单元」，
     * 真正派给谁、干到哪一步，看的是这下面的每道工序。
     */
    private java.util.List<com.ruoyi.file.domain.FileDevProcess> processes;

    /**
     * 这条支线的工序是否**全部完结**（2026-10-08）——**不是表字段**。
     *
     * 「待我验收」的「关闭任务」拿它决定提示口径。判据是：支线定义里的
     * 每一道工序都有记录且都已完结（'2' 验收通过 / '9' 已作废）。
     * <p>
     * 只看 processes 里已有的那几行是不够的 —— 工业化·开发线一共四道工序，
     * 只派了一道并做完时，那一道是 '2'，但这条线离完成还差三道，
     * 关闭它属于「强行收口」，不能报成「已全部验收通过」。
     */
    private Boolean lineAllDone;
}
