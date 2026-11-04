package com.ruoyi.file.service;

import com.ruoyi.file.domain.SysUserNotice;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户站内通知 Service
 */
public interface ISysUserNoticeService
{
    /**
     * 拉取当前登录人的未读通知
     *
     * @param userId 用户ID
     * @return total + items
     */
    Map<String, Object> pullUnread(Long userId);

    /**
     * 按ID标记已读，只作用于本人通知
     *
     * @param userId 用户ID
     * @param ids    通知ID集合
     * @return 更新行数
     */
    int markRead(Long userId, List<Long> ids);

    /**
     * 本人全部标记已读
     *
     * @param userId 用户ID
     * @return 更新行数
     */
    int markAllRead(Long userId);

    /**
     * 推送一条通知给多个用户，同一业务已有未读时跳过
     *
     * @param userIds    收件人
     * @param noticeType 类型
     * @param bizId      业务ID
     * @param title      标题
     * @param content    内容
     * @param linkPath   跳转路由
     * @return 实际插入条数
     */
    int push(Collection<Long> userIds, String noticeType, String bizId,
             String title, String content, String linkPath);

    /**
     * 按组编码查该组派发人员
     *
     * @param groupCode 组编码：system / industrial / data
     * @return 用户ID列表，组不存在派发人时返回空
     */
    List<Long> dispatcherIdsOfGroup(String groupCode);

    /**
     * 新任务派发给开发人员
     *
     * @param devUserIds 收件开发人员
     * @param taskNo     任务编号
     * @param taskName   任务名称（项目名或文件名）
     * @param processCnt 本次派出的工序数
     * @return 实际插入条数
     */
    int notifyTaskNew(Collection<Long> devUserIds, String taskNo, String taskName, int processCnt);

    /**
     * 开发人员提交工序，提醒该组派发人员验收
     *
     * @param groupCode 组编码
     * @param taskNo    任务编号
     * @param taskName  任务名称
     * @param devName   提交人昵称
     * @return 实际插入条数
     */
    int notifyProcessSubmitted(String groupCode, String taskNo, String taskName, String devName);

    /**
     * 需求落到本组，提醒该组派发人员
     *
     * @param groupCodes 组编码集合
     * @param fileId     需求表ID
     * @param fileName   需求表名称
     * @return 实际插入条数
     */
    int notifyAssignNew(Collection<String> groupCodes, String fileId, String fileName);

    /**
     * 新需求提交，提醒审核人员
     *
     * @param fileId   需求表ID
     * @param fileName 需求表名称
     * @param submitBy 提交人昵称
     * @return 实际插入条数
     */
    int notifyReqSubmit(String fileId, String fileName, String submitBy);
}
