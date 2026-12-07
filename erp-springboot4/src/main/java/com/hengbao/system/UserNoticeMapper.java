package com.hengbao.system;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 查询和更新用户的站内通知。
 * @author pigzhu
 */
@Mapper
public interface UserNoticeMapper {
    /**
     * 查询本人最近 50 条未读通知及未读总数。
     * @param userId 收件人用户 ID
     * @return 最近未读通知
     */
    @Select("""
            select top (50) notice_id, user_id, notice_type, biz_id, title, content, link_path,
                   is_read, create_time, read_time, count_big(*) over () as unread_total
            from sys_user_notice
            where user_id = #{userId} and is_read = '0'
            order by create_time desc, notice_id desc
            """)
    List<Notice> unread(@Param("userId") long userId);

    /**
     * 将本人指定的未读通知标为已读。
     * @param userId 收件人用户 ID
     * @param ids 非空通知 ID 批次
     */
    @Update("""
            <script>
            update sys_user_notice set is_read = '1', read_time = getdate()
            where user_id = #{userId} and is_read = '0' and notice_id in
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    void read(@Param("userId") long userId, @Param("ids") List<Long> ids);

    /**
     * 将本人全部未读通知标为已读。
     * @param userId 收件人用户 ID
     */
    @Update("""
            update sys_user_notice set is_read = '1', read_time = getdate()
            where user_id = #{userId} and is_read = '0'
            """)
    void readAll(@Param("userId") long userId);

    /**
     * 通知启用的审核人员处理新提交的需求。
     * @param fileId 需求 ID
     * @param content 通知文字
     */
    @Insert("""
            insert into sys_user_notice (user_id, notice_type, biz_id, title, content, link_path, is_read, create_time)
            select u.user_id, 'req_submit', #{fileId}, N'新需求待审核', #{content}, '/audit?tab=pending', '0', getdate()
            from sys_user u where u.status = '0' and u.del_flag = '0'
              and exists (select 1 from sys_user_role ur join sys_role r on r.role_id = ur.role_id
                          where ur.user_id = u.user_id and r.role_key = 'audit'
                            and r.status = '0' and r.del_flag = '0')
              and not exists (select 1 from sys_user_notice n with (updlock, holdlock)
                              where n.user_id = u.user_id and n.notice_type = 'req_submit'
                                and n.biz_id = #{fileId} and n.is_read = '0')
            """)
    void notifySubmitted(@Param("fileId") String fileId, @Param("content") String content);

    /**
     * 写入一条未读通知，同一业务提醒仅保留一条未读记录。
     * @param userId 收件人 ID
     * @param type 通知类型
     * @param bizId 业务编号
     * @param title 通知标题
     * @param content 通知文字
     * @param link 页面入口
     */
    @Insert("""
            insert into sys_user_notice (user_id, notice_type, biz_id, title, content, link_path, is_read, create_time)
            select #{userId}, #{type}, #{bizId}, #{title}, #{content}, #{link}, '0', getdate()
            where not exists (select 1 from sys_user_notice with (updlock, holdlock)
                              where user_id = #{userId} and notice_type = #{type} and biz_id = #{bizId} and is_read = '0')
            """)
    void push(@Param("userId") long userId, @Param("type") String type, @Param("bizId") String bizId,
              @Param("title") String title, @Param("content") String content, @Param("link") String link);

    /**
     * 通知内容和本次查询中的未读总数。
     * @author pigzhu
     */
    record Notice(long noticeId, long userId, String noticeType, String bizId, String title, String content,
                  String linkPath, String isRead, Date createTime, Date readTime, @JsonIgnore long unreadTotal) {}
}
