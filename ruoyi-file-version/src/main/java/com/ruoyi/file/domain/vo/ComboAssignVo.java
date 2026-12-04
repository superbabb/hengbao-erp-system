package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 「已派发」页签的组合视图：一条 = 一个已派发给工业化组的组合。
 *
 * @author ruoyi
 */
@Data
public class ComboAssignVo
{
    /** 组合ID */
    private String comboId;

    /** 组合标签（成员文件名以 $ 拼接，展示时需截断） */
    private String comboLabel;

    /** 主成员（槽位最小的那张）的展示名 */
    private String mainFileName;

    /** 主成员的需求表ID */
    private String mainFileId;

    /** 成员表数量 */
    private Integer elemCount;

    /** 组合状态：1 已派发、2 已完成 */
    private String status;

    /** 派发人账号 */
    private String assignBy;

    /** 派发人昵称 */
    private String assignByName;

    /** 派发时间 */
    private Date assignTime;

    /** 派发去向组 */
    private String groupCode;

    /** 终止标记：'1' 已终止 */
    private String closeFlag;

    /** 工业化线任务号（未派工序时为空） */
    private String taskNo;

    /** 任务状态：20 进行中、30 待结单、40 已结单 */
    private String taskStatus;

    /** 成员表 */
    private List<Item> members;

    /** 组合成员：需求表定位信息 */
    @Data
    public static class Item
    {
        /** 需求表ID */
        private String fileId;

        /** 需求表展示名 */
        private String fileName;

        /** 需求编号 */
        private String reqCode;

        /** 当前状态码 */
        private String auditStatus;
    }
}
