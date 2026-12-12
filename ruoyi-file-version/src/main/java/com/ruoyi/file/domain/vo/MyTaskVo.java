package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「我的任务」页的一行：一个开发过程 + 它所属需求的展示信息。
 *
 * @author ruoyi
 */
@Data
public class MyTaskVo
{
    /** 过程ID */
    private String processId;

    /** 需求ID */
    private String fileId;

    /** 所属派发记录（人级） */
    private String assignId;

    /** 所属任务ID（新任务体系）；无任务的旧数据为 null */
    private Long taskId;

    /** 所属任务编号（新任务体系）；无任务的旧数据为 null */
    private String taskNo;

    /** 线路：system / data / industrial_dev */
    private String lineType;

    /** 过程编码 */
    private String processCode;

    /** 过程名 */
    private String processName;

    /** 串行序号 */
    private Integer seqNo;

    /** 是否必须附件：1 是，0 否 */
    private String needAttach;

    /** 0 未开始 / 1 待验收 / 2 已完成 */
    private String status;

    /** 附件物理路径 */
    private String attachPath;

    /** 附件原始名 */
    private String attachName;

    /** 开发说明 */
    private String devRemark;

    /** 开发人员点完成的时间 */
    private Date devFinishTime;

    /** 验收意见（不通过时是原因） */
    private String verifyRemark;

    /** 开发人员账号（验收时用来看是谁提交的） */
    private String devUserName;

    // ---- 以下来自 sys_file，用于列表展示 ----

    /**
     * 需求展示名，取最新版本的原始名。
     */
    private String fileName;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /** 当前路径 */
    private String currentPath;

    /** 组包名：组工业化包工序提交时填写，验收方据此核对 */
    private String packageName;

    /** 开发提交的 SVN 地址，一行一条 */
    private String svnUrl;

    /** 所属工业化单；只有组包及其后工序带值 */
    private String paramId;
}
