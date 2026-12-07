package com.hengbao.file.mapper;

import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 写入工序办理结果，并查询任务及需求的结单条件。
 * @author pigzhu
 */
@Mapper
public interface DevProcessWriteMapper {
    String SCOPE = """
              and (process_id = #{process.processId}
                   or (task_id = #{process.taskId,jdbcType=BIGINT}
                       and line_type = #{process.lineType} and process_code = #{process.processCode}))
            """;

    /**
     * 根据主键查询工序业务字段。
     * @param processId 工序 ID
     * @return 工序记录
     */
    @Select("select * from sys_file_dev_process where process_id = #{processId}")
    DevProcessRow process(@Param("processId") String processId);

    /**
     * 锁定任务，串行处理同一任务的工序变更。
     * @param taskId 任务 ID
     * @return 有效任务
     */
    @Select("""
            select * from sys_dev_task with (updlock, rowlock)
            where task_id = #{taskId} and isnull(del_flag, '0') = '0'
            """)
    DevTaskRow lockTask(@Param("taskId") long taskId);

    /**
     * 提交本人同批待办工序，数据组直接完成。
     * @param process 工序范围
     * @param result 办理结果
     * @return 更新行数
     */
    @Update("""
            update sys_file_dev_process set status = #{result.status},
                dev_user_id = #{result.userId}, dev_user_name = #{result.userName},
                attach_path = coalesce(#{result.attachPath,jdbcType=NVARCHAR}, attach_path),
                attach_name = coalesce(#{result.attachName,jdbcType=NVARCHAR}, attach_name),
                package_name = coalesce(#{result.packageName,jdbcType=NVARCHAR}, package_name),
                dev_remark = #{result.remark,jdbcType=NVARCHAR}, dev_finish_time = getdate()
            where status = '0'
              and (dev_user_id = #{result.userId} or (dev_user_id is null and process_id = #{process.processId}))
            """ + SCOPE)
    int submit(@Param("process") DevProcessRow process, @Param("result") Submission result);

    /**
     * 验收同批已提交工序。
     * @param process 工序范围
     * @param status 验收后的状态
     * @param actor 验收账号
     * @param name 验收人昵称
     * @param remark 验收说明
     * @return 更新行数
     */
    @Update("""
            update sys_file_dev_process set status = #{status}, verify_by = #{actor},
                verify_name = #{name}, verify_time = getdate(), verify_remark = #{remark,jdbcType=NVARCHAR}
            where status = '1'
            """ + SCOPE)
    int verify(@Param("process") DevProcessRow process, @Param("status") String status,
               @Param("actor") String actor, @Param("name") String name, @Param("remark") String remark);

    /**
     * 为同批未提交工序更换开发人员。
     * @param process 工序范围
     * @param userId 新开发人员 ID
     * @param userName 新开发人员账号
     * @return 更新行数
     */
    @Update("""
            update sys_file_dev_process set dev_user_id = #{userId}, dev_user_name = #{userName}
            where status = '0'
            """ + SCOPE)
    int reassign(@Param("process") DevProcessRow process, @Param("userId") long userId,
                 @Param("userName") String userName);

    /**
     * 同步工业化任务对应参数单的包名。
     * @param taskId 任务 ID
     * @param packageName 包名
     */
    @Update("""
            update p set package_name = #{packageName}, update_time = getdate()
            from sys_ind_param p join sys_ind_prod_task b on b.param_id = p.param_id
            where b.task_id = #{taskId}
            """)
    void updatePackage(@Param("taskId") long taskId, @Param("packageName") String packageName);

    /**
     * 查询任务关联的需求 ID。
     * @param taskId 任务 ID
     * @return 关联需求 ID
     */
    @Select("select file_id from sys_dev_task_file where task_id = #{taskId} order by file_id")
    List<String> fileIds(@Param("taskId") long taskId);

    /**
     * 自动结单正在开发的任务。
     * @param taskId 任务 ID
     * @param actor 结单账号
     * @return 更新行数
     */
    @Update("""
            update sys_dev_task set task_status = '40', close_by = #{actor}, close_time = getdate(),
                update_by = #{actor}, update_time = getdate()
            where task_id = #{taskId} and task_status = '20' and isnull(del_flag, '0') = '0'
            """)
    int closeTask(@Param("taskId") long taskId, @Param("actor") String actor);

    /**
     * 在组合内各任务均结单后完成该组合。
     * @param comboId 组合 ID
     */
    @Update("""
            update sys_req_combo set status = '2'
            where combo_id = #{comboId} and status = '1' and isnull(close_flag, '0') = '0'
              and not exists (select 1 from sys_dev_task t where t.combo_id = #{comboId}
                              and isnull(t.del_flag, '0') = '0' and t.task_status != '40')
            """)
    void finishCombo(@Param("comboId") String comboId);

    /**
     * 检查需求的组合和组派发是否全部办理完毕。
     * @param fileId 需求 ID
     * @return 可以完成需求时为 true
     */
    @Select("""
            with combos as (
                select c.status, c.close_flag from sys_req_combo c
                join sys_req_combo_item i on i.combo_id = c.combo_id
                where i.file_id = #{fileId} and c.del_flag = '0'
            ), groups as (
                select assign_id, group_code, close_flag from sys_file_assign
                where file_id = #{fileId} and assign_level = 'group'
                  and (group_code != 'industrial' or not exists (select 1 from combos))
            )
            select cast(case when (exists (select 1 from combos) or exists (select 1 from groups))
               and not exists (select 1 from combos where status in ('0', '1') and isnull(close_flag, '0') = '0')
               and not exists (
                 select 1 from groups g
                 outer apply (select count(*) as total, count(case when t.task_status != '40' then 1 end) as pending
                              from sys_dev_task t join sys_dev_task_file f on f.task_id = t.task_id
                              where f.file_id = #{fileId} and t.group_code = g.group_code
                                and isnull(t.del_flag, '0') = '0') t
                 where exists (select 1 from sys_file_assign s join sys_file_dev_process p on p.assign_id = s.assign_id
                               where s.parent_assign_id = g.assign_id and p.status not in ('2', '9'))
                    or (not exists (select 1 from sys_file_assign s where s.parent_assign_id = g.assign_id
                                    and s.assign_level in ('staff', 'rework'))
                        and (t.pending > 0 or (t.total = 0 and isnull(g.close_flag, '0') = '0')))
               ) then 1 else 0 end as bit)
            """)
    boolean canFinish(@Param("fileId") String fileId);

    /**
     * 提交工序时写入的人员、附件和包名。
     * @author pigzhu
     */
    record Submission(String status, long userId, String userName, String attachPath, String attachName,
                      String remark, String packageName) {}
}

