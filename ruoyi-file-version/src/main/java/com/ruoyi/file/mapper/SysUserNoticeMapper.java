package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysUserNotice;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户站内通知 Mapper
 */
public interface SysUserNoticeMapper
{
    /**
     * 插入通知；同一用户同一业务已有未读通知时不重复插入。
     *
     * @param notice 通知
     * @return 实际插入行数
     */
    int insertIfUnreadAbsent(SysUserNotice notice);

    /**
     * 查某用户的未读通知（按时间倒序，50 条）
     *
     * @param userId 用户ID
     * @return 通知列表
     */
    List<SysUserNotice> selectUnread(@Param("userId") Long userId);

    /**
     * 查某用户的未读通知数
     *
     * @param userId 用户ID
     * @return 未读数
     */
    int countUnread(@Param("userId") Long userId);

    /**
     * 按ID标记已读，限定本人，避免改到他人通知。
     *
     * @param userId 用户ID
     * @param ids    通知ID集合
     * @return 更新行数
     */
    int markRead(@Param("userId") Long userId, @Param("ids") List<Long> ids);

    /**
     * 本人全部未读标记已读
     *
     * @param userId 用户ID
     * @return 更新行数
     */
    int markAllRead(@Param("userId") Long userId);

    /**
     * 按角色标识查用户ID（仅启用且未删除的用户）
     *
     * @param roleKey 角色标识
     * @return 用户ID列表
     */
    List<Long> selectUserIdsByRoleKey(@Param("roleKey") String roleKey);
}
