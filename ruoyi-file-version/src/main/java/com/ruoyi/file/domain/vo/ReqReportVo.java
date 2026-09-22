package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 「报告汇总」视图（T26，2026-09-21）。
 *
 * <p>把一个需求下**所有线**的过程与附件汇总在一处 ——
 * 原先这些附件分散在各条线的过程记录里，验收时得逐个点开看。
 *
 * <p>覆盖全部三条线（数据组 / 系统组 / 工业化组的开发与测试支线），
 * 以及返工（{@code assign_level='rework'}）开出来的线。
 *
 * <p>为什么单独做 VO：一条线要显示开发人员、上级验收情况，
 * 过程要显示附件与状态，这些都是「组装」出来的，
 * 在 {@code FileAssign} / {@code FileDevProcess} 实体上无处安放。
 *
 * @author ruoyi
 */
@Data
public class ReqReportVo
{
    /** 需求ID */
    private String fileId;

    /** 需求展示名 */
    private String fileName;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /** 当前路径 */
    private String currentPath;

    /** 整单状态（字典 req_status） */
    private String auditStatus;

    /** 过程总数 */
    private int processCount;

    /** 有附件的过分数 */
    private int attachCount;

    /** 全部线（按派发时间排序） */
    private List<Line> lines = new ArrayList<>();

    /** 一条线（一次人员级派发） */
    @Data
    public static class Line
    {
        /** 派发记录ID */
        private String assignId;

        /** 支线编码（system / data / industrial_dev / industrial_test） */
        private String lineType;

        /** 所属组编码 */
        private String groupCode;

        /** {@code staff} 常规派人 / {@code rework} 返工开出来的线 */
        private String assignLevel;

        /** 开发人员账号 */
        private String devUserName;

        /** 开发人员昵称 */
        private String devUserNickName;

        /** 派发时间 */
        private Date assignTime;

        /** 上级验收时间（子组的线才有） */
        private Date upperVerifyTime;

        /** 上级验收人 */
        private String upperVerifyName;

        /** 这条线是否已完成（过程全 '2'，子组的线还要求上级验收已过） */
        private boolean done;

        /** 该线的过程（按序号排序） */
        private List<Process> processes = new ArrayList<>();
    }

    /** 一条过程 */
    @Data
    public static class Process
    {
        private String processId;

        private Integer seqNo;

        private String processName;

        /** 过程状态：0 未开始 / 1 待验收 / 2 已完成 */
        private String status;

        /** 1 = 该过程按模板要求必须传附件 */
        private String needAttach;

        /** 附件原始名 */
        private String attachName;

        /** 是否已上传附件 */
        private boolean hasAttach;

        /** 开发说明 */
        private String devRemark;

        /** 验收意见 */
        private String verifyRemark;

        /** 提交人（自助式的线是认领时写上的） */
        private String devUserName;

        /** 提交时间 */
        private Date devFinishTime;
    }
}
