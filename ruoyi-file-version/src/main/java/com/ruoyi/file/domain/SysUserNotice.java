package com.ruoyi.file.domain;

import lombok.Data;

import java.util.Date;

/**
 * 用户站内通知 sys_user_notice
 */
@Data
public class SysUserNotice
{
    private Long noticeId;

    /** 收件人用户ID */
    private Long userId;

    /** 类型：task_new 新任务、process_done 工序提交、assign_new 需求落到本组、req_submit 新需求待审核 */
    private String noticeType;

    /** 业务ID：任务编号或需求表ID，用于同一条业务不重复提醒 */
    private String bizId;

    private String title;

    private String content;

    /** 点击后的跳转路由 */
    private String linkPath;

    /** 0 未读、1 已读 */
    private String isRead;

    private Date createTime;

    private Date readTime;
}
