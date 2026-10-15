package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「开发组派发」页的一行：一条已经派到某个组、但还没往下分派的待办。
 *
 * <p>V1.6（2026-09-20）新增。第 2 层派发的入口页要用它 ——
 * 开发组派发组长打开页面，看到的是「审核已经派到开发组的需求」，
 * 每条还要能看出**已经往下派到了哪些组**，免得重复派。
 *
 * <p>为什么不直接返回 {@code FileAssign}：那条记录里只有 file_id，
 * 而页面要显示需求名与编号；另外「已派到哪些子组」是聚合出来的，
 * 在实体上无处安放。这里由 SQL 一次带出。
 *
 * @author ruoyi
 */
@Data
public class DevAssignVo
{
    /** 组级派发记录ID（派到这个组的那一条） */
    private String assignId;

    /**
     * 2026-09-23：「已派人」表下沉到**工序**粒度后用的字段。
     * 新任务体系不写 sys_file_assign，所以 assign_id / assign_by_name
     * 在新数据上拿不到，改由工序自己的 process_id 定位。
     */
    private String processId;
    private String processName;

    /** 需求ID */
    private String fileId;

    /** 派发针对的版本ID */
    private String versionId;

    /** 派发人昵称 */
    private String assignByName;

    /** 派发时间 */
    private Date assignTime;

    /**
     * 已经分派到的下辖组，逗号分隔（如 {@code system,industrial}）。
     * <p>
     * 空串表示一个都还没往下派 —— 这正是本页要处理的待办。
     */
    private String assignedGroups;

    /**
     * 该需求在本组**已建过任务的支线**（逗号拼接，S3.5 / 2026-09-22）。
     * <p>
     * 前端据此把已派的支线从「逐工序派人」弹窗里去掉 ——
     * 工业化组有两条支线，派完一条后不该再让用户看到它。
     */
    private String dispatchedLines;

    /**
     * 这条记录属于哪个组（system / industrial）。
     * <p>
     * 2026-09-20 补：派人时**组由这条记录本身决定**，不让用户再选一次 ——
     * 它就是某个组的待办，用户（哪怕是管理员）也没有“选别的组”的道理。
     */
    private String groupCode;

    // ---- 以下来自 sys_file，用于列表展示 ----

    /**
     * 需求展示名。
     * <p>
     * 取**最新版本**的原始名，而不是 {@code sys_file.file_name} ——
     * 同上「我的任务」页的理由：后者是最初上传那个名字，传新版本不会变。
     */
    private String fileName;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /**
     * 项目 ID（2026-10-15）。
     * <p>
     * 只有**系统线**的待分派行才有值 —— 项目体系仅对系统组生效
     * （工业化线 / 数据组线的 {@code sys_dev_task.project_id} 恒为 NULL）。
     * <p>
     * 用途：待分派列表按项目归并成一条时，前端要知道这一行代表哪个项目
     * （点击「逐工序派人」时传下去）。
     */
    private String projectId;

    /**
     * 归并后这一行**代表同一项目下的几张需求表**（2026-10-15）。
     * <p>
     * 仅当按项目归并（系统线且 projectId 非空）时 &gt; 1，
     * 前端据此显示「项目名（N 张表）」；其余情况恒为 1。
     */
    private Integer projectFileCount;

    /** 当前路径 */
    private String currentPath;

    // ---- 以下仅「已派人 / 可更换人员」列表（T13）用 ----

    /**
     * 支线编码（{@code system} / {@code industrial_dev} / {@code industrial_test}）。
     * <p>
     * 只有**人员级**记录才有值 —— 组级记录的 line_type 是空的
     * （工业化组一条组级记录对应两条支线，支线要等派人时才定）。
     */
    private String lineType;

    /** 当前被派的开发人员ID（更换人员时用来把「他本人」在选项里置灰） */
    private Long devUserId;

    /** 当前被派的开发人员账号 */
    private String devUserName;

    /** 当前被派的开发人员昵称 */
    private String devUserNickName;
}
