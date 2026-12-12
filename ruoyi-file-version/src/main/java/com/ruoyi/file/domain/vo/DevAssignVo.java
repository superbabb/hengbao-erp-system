package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「开发组派发」页的一行：一条已经派到某个组、但还没往下分派的待办。
 *
 * @author ruoyi
 */
@Data
public class DevAssignVo
{
    /** 组级派发记录ID（派到这个组的那一条） */
    private String assignId;

    /**
     * 工序ID（新任务体系下用它定位「已派人」行）。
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
     */
    private String assignedGroups;

    // ---- 以下仅任务级「可返工」行用 ----

    /** 任务ID；任务级返工行才有值 */
    private Long taskId;

    /** 任务编号（如 {@code DS261015-01}）；任务级返工行才有值 */
    private String taskNo;

    /** 该任务覆盖的需求表数 */
    private Integer taskFileCount;

    /**
     * 同一任务同一工序编码下未开始工序涉及的开发人员数。
     * <p>
     * 大于 1 表示混合（追加表时可另选人），此时不允许按「同人」拦截换人，
     * 否则无法把整批归一到代表工序的人。
     */
    private Integer devUserCount;

    /**
     * 该需求在本组已建过任务的支线（逗号拼接）。
     */
    private String dispatchedLines;

    /**
     * 这条记录属于哪个组（system / industrial）。
     */
    private String groupCode;

    // ---- 以下来自 sys_file，用于列表展示 ----

    /**
     * 需求展示名，取最新版本的原始名。
     */
    private String fileName;

    /**
     * 任务覆盖的需求表名称，多个以「、」拼接。
     * <p>
     * 仅任务级「可返工」行填充：任务名（sys_dev_task.project_name）可能为空，
     * 列表直接展示需求表名更直观。
     */
    private String fileNames;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /**
     * 项目 ID；只有系统线的待分派行才有值。
     */
    private String projectId;

    /**
     * 归并后这一行代表同一项目下的需求表数；其余情况恒为 1。
     */
    private Integer projectFileCount;

    /**
     * 该需求表是否已有未结单任务（'1' / '0'）。
     * 临时派单多选时用它置灰：勾了也派不出去。
     */
    private String inProgress;

    /** 当前路径 */
    private String currentPath;

    // ---- 以下仅「已派人 / 可更换人员」列表用 ----

    /**
     * 支线编码（{@code system} / {@code industrial_dev}）；只有人员级记录才有值。
     */
    private String lineType;

    /** 当前被派的开发人员ID（更换人员时把本人置灰） */
    private Long devUserId;

    /** 当前被派的开发人员账号 */
    private String devUserName;

    /** 当前被派的开发人员昵称 */
    private String devUserNickName;

    // ---- 以下仅组合行填写 ----

    /** 所属组合 ID；非组合行为空 */
    private String comboId;

    /** 组合是否已有未结单任务（1 / 0）：1 表示该组合正在做，继续派发不要求建单 */
    private Integer comboHasTask;

    /** 组合键：成员 file_id 按槽位顺序用 $ 拼接 */
    private String comboKey;

    /** 组合展示名：成员需求表名用 $ 拼接 */
    private String comboLabel;

    /** 组合成员数 */
    private Integer comboFileCount;

    /** 本次一起派发的需求表，逗号分隔。组合行为全部成员，其余行为单表 */
    private String fileIds;

    /** 工业化单号：工业化组的任务级行才有值 */
    private String industrialCode;

    /** 芯片型号（模块）：工业化单行的三要素之一 */
    private String chipModel;

    /** 数据类型：工业化单行的三要素之一，兼作「工单 / 需求表」行分类依据 */
    private String dataType;
}
