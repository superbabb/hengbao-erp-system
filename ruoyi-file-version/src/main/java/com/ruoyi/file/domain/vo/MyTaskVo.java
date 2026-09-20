package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「我的任务」页的一行：一个开发过程 + 它所属需求的展示信息。
 * <p>
 * 为什么不直接返回 {@code FileDevProcess}：那是个纯过程记录，只有 file_id，
 * 而页面上要显示需求名与编号 —— 让前端再逐条去查需求是 N+1 次请求。
 * 这里由 SQL 一次 join 带出来。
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

    /** 线路：system / data / industrial_dev / industrial_test */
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

    /** 开发人员账号（验收时用来看是谁提交的）；T27 新增 */
    private String devUserName;

    // ---- 以下来自 sys_file，用于列表展示 ----

    /**
     * 需求展示名。
     * <p>
     * 取**最新版本**的原始名，而不是 {@code sys_file.file_name} ——
     * 后者是最初上传那个名字，连续传几个版本它不会变。
     */
    private String fileName;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /** 当前路径 */
    private String currentPath;
}
