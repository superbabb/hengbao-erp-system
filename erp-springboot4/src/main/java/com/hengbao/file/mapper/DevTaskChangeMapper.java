package com.hengbao.file.mapper;

import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import java.util.List;
import org.apache.ibatis.annotations.*;

/**
 * 写入任务变更、工序归档和派发关闭信息。
 * @author pigzhu
 */
@Mapper
public interface DevTaskChangeMapper {
    String PROCESS_SCOPE = """
            where task_id = #{taskId}
              and (#{seqNo,jdbcType=INTEGER} is null or seq_no >= #{seqNo,jdbcType=INTEGER})
              and (#{fileId,jdbcType=VARCHAR} is null or file_id = #{fileId,jdbcType=VARCHAR})
            """;

    /**
     * 归档返工点以后的工序或移除需求的工序。
     * @param taskId 任务 ID
     * @param seqNo 可选的起始序号
     * @param fileId 可选的需求 ID
     * @param taskNo 原任务编号
     * @param actor 操作账号
     * @param reason 归档原因
     * @return 归档行数
     */
    @Insert("""
            insert into sys_file_dev_process_hist (process_id, file_id, assign_id, task_id, line_type,
                process_code, process_name, seq_no, need_attach, status, attach_path, attach_name,
                dev_user_id, dev_user_name, dev_finish_time, dev_remark, verify_by, verify_name, verify_time,
                verify_remark, create_by, create_time, archived_by, archived_time, archived_reason,
                rework_round, archived_task_no)
            select process_id, file_id, assign_id, task_id, line_type,
                process_code, process_name, seq_no, need_attach, status, attach_path, attach_name,
                dev_user_id, dev_user_name, dev_finish_time, dev_remark, verify_by, verify_name, verify_time,
                verify_remark, create_by, create_time, #{actor}, getdate(), #{reason},
                (select isnull(max(h.rework_round), 0) + 1 from sys_file_dev_process_hist h where h.task_id = #{taskId}),
                #{taskNo}
            from sys_file_dev_process
            """ + PROCESS_SCOPE)
    int archive(@Param("taskId") long taskId, @Param("seqNo") Integer seqNo, @Param("fileId") String fileId,
                @Param("taskNo") String taskNo, @Param("actor") String actor, @Param("reason") String reason);

    /**
     * 移除已经归档的当前轮工序。
     * @param taskId 任务 ID
     * @param seqNo 可选的起始序号
     * @param fileId 可选的需求 ID
     * @return 删除行数
     */
    @Delete("delete from sys_file_dev_process " + PROCESS_SCOPE)
    int removeProcesses(@Param("taskId") long taskId, @Param("seqNo") Integer seqNo, @Param("fileId") String fileId);

    /**
     * 解除任务与需求表的关联。
     * @param taskId 任务 ID
     * @param fileId 需求 ID
     */
    @Delete("delete from sys_dev_task_file where task_id = #{taskId} and file_id = #{fileId}")
    void unlink(@Param("taskId") long taskId, @Param("fileId") String fileId);

    /**
     * 保存任务编辑后的业务字段。
     * @param task 编辑后的任务
     */
    @Update("""
            update sys_dev_task set task_no = #{taskNo}, project_id = #{projectId,jdbcType=VARCHAR},
                project_name = #{projectName,jdbcType=NVARCHAR}, project_type = #{projectType,jdbcType=NVARCHAR},
                category = #{category,jdbcType=NVARCHAR}, order_no = #{orderNo,jdbcType=NVARCHAR},
                expect_finish_time = #{expectFinishTime,jdbcType=TIMESTAMP},
                dispatch_expect_time = #{dispatchExpectTime,jdbcType=TIMESTAMP},
                remark = #{remark,jdbcType=NVARCHAR}, worker_remark = #{workerRemark,jdbcType=NVARCHAR},
                source_file_id = #{sourceFileId,jdbcType=VARCHAR}, update_by = #{updateBy}, update_time = getdate()
            where task_id = #{taskId}
            """)
    void edit(DevTaskRow task);

    /**
     * 关闭待重新派发的旧任务。
     * @param taskId 任务 ID
     * @param actor 操作账号
     */
    @Update("""
            update sys_dev_task set del_flag = '1', update_by = #{actor}, update_time = getdate()
            where task_id = #{taskId}
            """)
    void retire(@Param("taskId") long taskId, @Param("actor") String actor);

    /**
     * 将已结单任务恢复为开发中并清除结单痕迹。
     * @param taskId 任务 ID
     * @param actor 操作账号
     */
    @Update("""
            update sys_dev_task set task_status = '20', close_by = null, close_time = null,
                verify_by = null, verify_time = null, verify_name = null, verify_remark = null,
                real_finish_time = null, update_by = #{actor}, update_time = getdate()
            where task_id = #{taskId} and task_status = '40'
            """)
    void reopen(@Param("taskId") long taskId, @Param("actor") String actor);

    /**
     * 返工时重新打开已完成组合。
     * @param comboId 组合 ID
     */
    @Update("""
            update sys_req_combo set status = '1'
            where combo_id = #{comboId} and status = '2' and isnull(close_flag, '0') = '0'
            """)
    void reopenCombo(@Param("comboId") String comboId);

    /**
     * 写入任务编辑、返工或终止的变更记录。
     * @param task 任务
     * @param type 操作类型
     * @param before 变更前快照
     * @param after 变更后快照
     * @param actor 操作账号
     */
    @Insert("""
            insert into sys_dev_task_change_log (task_id, task_no, change_type, before_json, after_json, changed_by, changed_time)
            values (#{task.taskId}, #{task.taskNo}, #{type}, #{before}, #{after}, #{actor}, getdate())
            """)
    void record(@Param("task") DevTaskRow task, @Param("type") String type, @Param("before") String before,
                @Param("after") String after, @Param("actor") String actor);

    /**
     * 锁定当前派发记录。
     * @param id 派发 ID
     * @return 派发人、组、需求及状态
     */
    @Select("""
            select assign_id, file_id, group_code, line_type, assign_level, parent_assign_id, version_id,
                   dev_user_id, close_flag, upper_verify_time from sys_file_assign with (updlock, rowlock)
            where assign_id = #{id}
            """)
    Assignment assignment(@Param("id") String id);

    /**
     * 查询人员级派发的当前工序。
     * @param id 派发 ID
     * @return 按办理顺序排列的工序
     */
    @Select("select * from sys_file_dev_process where assign_id = #{id} order by seq_no, process_id")
    List<DevProcessRow> assignmentProcesses(@Param("id") String id);

    /**
     * 更新派发记录的开发人员。
     * @param id 派发 ID
     * @param userId 新开发人员 ID
     * @param userName 新开发人员账号
     * @param nickName 新开发人员昵称
     */
    @Update("""
            update sys_file_assign set dev_user_id = #{userId}, dev_user_name = #{userName}, dev_user_nick_name = #{nickName}
            where assign_id = #{id}
            """)
    void assignee(@Param("id") String id, @Param("userId") long userId, @Param("userName") String userName,
                  @Param("nickName") String nickName);

    /**
     * 改派尚未提交的派发工序。
     * @param id 派发 ID
     * @param userId 新开发人员 ID
     * @param userName 新开发人员账号
     * @return 改派行数
     */
    @Update("""
            update sys_file_dev_process set dev_user_id = #{userId}, dev_user_name = #{userName}
            where assign_id = #{id} and status = '0'
            """)
    int reassign(@Param("id") String id, @Param("userId") long userId, @Param("userName") String userName);

    /**
     * 写入返工线工序或任务终止的缺省工序。
     * @param row 工序内容
     */
    @Insert("""
            insert into sys_file_dev_process (process_id, file_id, assign_id, task_id, line_type, process_code,
                process_name, seq_no, need_attach, status, dev_user_id, dev_user_name, attach_path, attach_name,
                dev_remark, dev_finish_time, verify_remark, create_by, create_time)
            values (#{processId}, #{fileId}, #{assignId,jdbcType=VARCHAR}, #{taskId,jdbcType=BIGINT}, #{lineType},
                #{processCode}, #{processName,jdbcType=NVARCHAR}, #{seqNo}, #{needAttach}, #{status},
                #{devUserId,jdbcType=BIGINT}, #{devUserName,jdbcType=NVARCHAR}, #{attachPath,jdbcType=NVARCHAR},
                #{attachName,jdbcType=NVARCHAR}, #{devRemark,jdbcType=NVARCHAR}, #{devFinishTime,jdbcType=TIMESTAMP},
                #{verifyRemark,jdbcType=NVARCHAR}, #{createBy}, getdate())
            """)
    void insertProcess(DevProcessRow row);

    /**
     * 查询组合中的未结单任务。
     * @param comboId 组合 ID
     * @param line 可选的支线过滤
     * @return 未结单任务 ID
     */
    @Select("""
            select task_id from sys_dev_task where combo_id = #{comboId}
              and isnull(del_flag, '0') = '0' and task_status != '40'
              and (#{line,jdbcType=VARCHAR} is null or line_type = #{line,jdbcType=VARCHAR})
            order by task_id
            """)
    List<Long> comboTasks(@Param("comboId") String comboId, @Param("line") String line);

    /**
     * 查询组派发所属的开发中任务。
     * @param assignId 源派发 ID
     * @param fileId 主需求 ID
     * @param group 组编码
     * @param line 可选的支线过滤
     * @return 未结单任务 ID
     */
    @Select("""
            select t.task_id from sys_dev_task t where t.group_code = #{group}
              and isnull(t.del_flag, '0') = '0' and t.task_status != '40'
              and (#{line,jdbcType=VARCHAR} is null or t.line_type = #{line,jdbcType=VARCHAR})
              and (t.source_assign_id = #{assignId}
                or (t.source_assign_id is null and t.combo_id is null and (t.source_file_id = #{fileId}
                    or exists (select 1 from sys_dev_task_file f where f.task_id = t.task_id and f.file_id = #{fileId}))))
            order by t.task_id
            """)
    List<Long> assignmentTasks(@Param("assignId") String assignId, @Param("fileId") String fileId,
                               @Param("group") String group, @Param("line") String line);

    /**
     * 保存组合终止信息。
     * @param comboId 组合 ID
     * @param actor 操作账号
     * @param nickName 操作人员昵称
     * @param remark 终止原因
     * @return 更新行数
     */
    @Update("""
            update sys_req_combo set close_flag = '1', close_by = #{actor}, close_by_name = #{nickName},
                close_time = getdate(), close_remark = #{remark,jdbcType=NVARCHAR}
            where combo_id = #{comboId} and status = '1' and isnull(close_flag, '0') = '0'
            """)
    int closeCombo(@Param("comboId") String comboId, @Param("actor") String actor, @Param("nickName") String nickName,
                   @Param("remark") String remark);

    /**
     * 派发记录及其人员归属。
     * @author pigzhu
     */
    record Assignment(String assignId, String fileId, String groupCode, String lineType, String assignLevel,
                      String parentAssignId, String versionId, Long devUserId, String closeFlag,
                      java.util.Date upperVerifyTime) {}
}

