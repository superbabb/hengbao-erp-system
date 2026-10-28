package com.ruoyi.file.domain;

import lombok.Data;

import java.util.Date;

/**
 * 工序历史记录 sys_file_dev_process_hist
 * <p>
 * 返工时把主表 {@link FileDevProcess} 中要重做的工序<b>整行</b>搬到这里，
 * 主表对应行删除。归档行不参与任何业务查询（结单判定、我的任务、
 * 工序明细、汇总报告都只看主表），因此保留全部字段对新流程零影响。
 * <p>
 * 保留 {@code processId} 是为了让附件下载接口能在主表查不到时回落本表 ——
 * 返工不会删除磁盘上的物理附件，历史附件仍可下载。
 *
 * @author ruoyi
 */
@Data
public class FileDevProcessHist
{
    /** 归档行主键（自增）；同一 process_id 允许出现多次 */
    private Long histId;

    /** 原工序ID，供附件下载 fallback 查询 */
    private String processId;

    /** 需求ID */
    private String fileId;

    /** 关联的派发记录ID */
    private String assignId;

    /** 所属任务ID */
    private Long taskId;

    /** 线路类型：system / industrial_dev / industrial_test / data */
    private String lineType;

    /** 过程编码，如 sys_dev / ind_checklist */
    private String processCode;

    /** 过程名 */
    private String processName;

    /** 串行序号，从 1 开始 */
    private Integer seqNo;

    /** 是否必须上传附件才能提交验收：1 是 / 0 否 */
    private String needAttach;

    /** 归档时的状态：0 未开始 / 1 待验收 / 2 已完成 / 9 已作废或不适用 */
    private String status;

    /** 附件物理路径（返工不删磁盘文件，仍可下载） */
    private String attachPath;

    /** 附件原始名 */
    private String attachName;

    /** 归档时的开发人员ID */
    private Long devUserId;

    /** 归档时的开发人员账号 */
    private String devUserName;

    /** 开发人员点「完成」的时间 */
    private Date devFinishTime;

    /** 开发说明 */
    private String devRemark;

    /** 验收人账号 */
    private String verifyBy;

    /** 验收人昵称 */
    private String verifyName;

    /** 验收时间 */
    private Date verifyTime;

    /** 验收意见 */
    private String verifyRemark;

    /** 原工序的创建人 */
    private String createBy;

    /** 原工序的创建时间 */
    private Date createTime;

    // ---- 归档元信息 ----

    /** 执行返工（归档）的操作人账号 */
    private String archivedBy;

    /** 归档时间 */
    private Date archivedTime;

    /** 归档原因，如「返工：从「检测表开发」重做」 */
    private String archivedReason;

    /** 第几轮返工，从 1 起 */
    private Integer reworkRound;

    /** 冗余任务编号，历史页展示时免 join */
    private String archivedTaskNo;

    /**
     * 开发人员昵称。
     * <p>
     * 不是表列，由查询 left join {@code sys_user} 得到，仅供界面展示。
     */
    private String devUserNickName;
}
