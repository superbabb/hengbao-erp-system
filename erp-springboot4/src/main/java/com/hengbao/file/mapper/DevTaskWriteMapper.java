package com.hengbao.file.mapper;

import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 持久化开发任务、工序、关联需求和工业化单绑定。
 * @author pigzhu
 */
@Mapper
public interface DevTaskWriteMapper {
    /**
     * 串行生成任务编号和处理派发范围。
     * @return SQL Server 应用锁结果
     */
    @Select("""
            declare @result int;
            exec @result = sys.sp_getapplock @Resource = 'hengbao.erp4.dev-task-dispatch',
                @LockMode = 'Exclusive', @LockOwner = 'Transaction', @LockTimeout = 5000;
            select @result
            """)
    int dispatchLock();

    /**
     * 写入新开发任务。
     * @param task 开发任务
     */
    @Insert("""
            insert into sys_dev_task (task_id, task_no, order_no, project_name, project_id, project_type, category,
                order_time, expect_finish_time, develop_user_id, develop_user_name, develop_user_nick_name,
                task_status, group_code, line_type, source_file_id, source_assign_id, combo_id, remark,
                create_by, create_time, del_flag)
            values (#{taskId}, #{taskNo}, #{orderNo,jdbcType=NVARCHAR}, #{projectName,jdbcType=NVARCHAR},
                #{projectId,jdbcType=VARCHAR}, #{projectType,jdbcType=NVARCHAR}, #{category,jdbcType=NVARCHAR},
                getdate(), #{expectFinishTime,jdbcType=TIMESTAMP}, #{developUserId,jdbcType=BIGINT},
                #{developUserName,jdbcType=NVARCHAR}, #{developUserNickName,jdbcType=NVARCHAR},
                '20', #{groupCode}, #{lineType}, #{sourceFileId,jdbcType=VARCHAR},
                #{sourceAssignId,jdbcType=VARCHAR}, #{comboId,jdbcType=VARCHAR}, #{remark,jdbcType=NVARCHAR},
                #{createBy}, getdate(), '0')
            """)
    void insertTask(DevTaskRow task);

    /**
     * 将需求关联到开发任务。
     * @param taskId 任务 ID
     * @param fileId 需求 ID
     * @param actor 创建账号
     */
    @Insert("""
            insert into sys_dev_task_file (task_id, file_id, create_by, create_time)
            select #{taskId}, #{fileId}, #{actor}, getdate()
            where not exists (select 1 from sys_dev_task_file where task_id = #{taskId} and file_id = #{fileId})
            """)
    void link(@Param("taskId") long taskId, @Param("fileId") String fileId, @Param("actor") String actor);

    /**
     * 写入派给人员的工序。
     * @param process 工序记录
     */
    @Insert("""
            insert into sys_file_dev_process (process_id, file_id, assign_id, task_id, line_type, process_code,
                process_name, seq_no, need_attach, status, dev_user_id, dev_user_name, create_by, create_time)
            values (#{processId}, #{fileId}, #{assignId,jdbcType=VARCHAR}, #{taskId}, #{lineType}, #{processCode},
                #{processName}, #{seqNo}, #{needAttach}, '0', #{devUserId}, #{devUserName}, #{createBy}, getdate())
            """)
    void insertProcess(DevProcessRow process);

    /**
     * 恢复此前标记为不适用的工序。
     * @param processId 工序 ID
     * @param userId 开发人员 ID
     * @param userName 开发人员账号
     */
    @Update("""
            update sys_file_dev_process set status = '0', dev_user_id = #{userId}, dev_user_name = #{userName},
                dev_finish_time = null, dev_remark = null
            where process_id = #{processId} and status = '9' and dev_remark like N'【不适用】%'
            """)
    void restoreProcess(@Param("processId") String processId, @Param("userId") long userId,
                        @Param("userName") String userName);

    /**
     * 写入工序补派后的任务预计完成时间。
     * @param task 开发任务
     */
    @Update("""
            update sys_dev_task set update_by = #{updateBy}, update_time = getdate(),
                expect_finish_time = case when expect_finish_time is null or expect_finish_time < #{expectFinishTime,jdbcType=TIMESTAMP}
                    then coalesce(#{expectFinishTime,jdbcType=TIMESTAMP}, expect_finish_time) else expect_finish_time end
            where task_id = #{taskId}
            """)
    void appendTask(DevTaskRow task);

    /**
     * 查询指定组在需求上的最新有效派发。
     * @param fileId 需求 ID
     * @param group 业务组编码
     * @return 组级派发 ID
     */
    @Select("""
            select top (1) assign_id from sys_file_assign
            where file_id = #{fileId} and group_code = #{group} and assign_level = 'group'
              and isnull(close_flag, '0') = '0'
            order by assign_time desc, assign_id desc
            """)
    String sourceAssignment(@Param("fileId") String fileId, @Param("group") String group);

    /**
     * 查找已关联需求的同支线开发中任务。
     * @param fileId 需求 ID
     * @param line 支线编码
     * @return 未结单任务 ID
     */
    @Select("""
            select top (1) t.task_id from sys_dev_task t
            where t.line_type = #{line} and isnull(t.del_flag, '0') = '0' and t.task_status != '40'
              and (t.source_file_id = #{fileId,jdbcType=VARCHAR}
                or exists (select 1 from sys_dev_task_file tf where tf.task_id = t.task_id and tf.file_id = #{fileId,jdbcType=VARCHAR}))
            order by t.create_time desc, t.task_id desc
            """)
    Long openTask(@Param("fileId") String fileId, @Param("line") String line);

    /**
     * 查找项目名称对应的有效项目。
     * @param name 项目名称
     * @return 项目 ID
     */
    @Select("select top (1) project_id from sys_project where project_name = #{name} and del_flag = '0' order by create_time")
    String project(@Param("name") String name);

    /**
     * 查询既有项目在最近任务上的类型和分类。
     * @param id 项目 ID
     * @return 项目的任务属性
     */
    @Select("""
            select top (1) project_type, category from sys_dev_task
            where project_id = #{id} and line_type = 'system' and isnull(del_flag, '0') = '0'
            order by create_time desc, task_id desc
            """)
    ProjectAttributes projectAttributes(@Param("id") String id);

    /**
     * 项目沿用的任务属性。
     * @author pigzhu
     */
    record ProjectAttributes(String projectType, String category) {}

    /**
     * 建立项目主记录。
     * @param id 项目 ID
     * @param name 项目名称
     * @param actor 创建账号
     */
    @Insert("""
            insert into sys_project (project_id, project_name, create_by, create_time, del_flag)
            values (#{id}, #{name}, #{actor}, getdate(), '0')
            """)
    void insertProject(@Param("id") String id, @Param("name") String name, @Param("actor") String actor);

    /**
     * 读取可绑定的工业化参数单及数据类型。
     * @param paramId 参数单 ID
     * @return 参数单绑定信息
     */
    @Select("""
            select param_id, combo_id, data_type from sys_ind_param
            where param_id = #{paramId} and isnull(del_flag, '0') = '0'
            """)
    OrderBinding order(@Param("paramId") String paramId);

    /**
     * 记录工业化参数单与任务的绑定。
     * @param id 绑定 ID
     * @param taskId 任务 ID
     * @param order 参数单信息
     * @param actor 操作账号
     */
    @Update("""
            update sys_ind_prod_task set param_id = #{order.paramId}, data_type = #{order.dataType,jdbcType=NVARCHAR}
            where task_id = #{taskId};
            if @@rowcount = 0
                insert into sys_ind_prod_task (id, param_id, task_id, data_type, create_by, create_time)
                values (#{id}, #{order.paramId}, #{taskId}, #{order.dataType,jdbcType=NVARCHAR}, #{actor}, getdate())
            """)
    void bindOrder(@Param("id") String id, @Param("taskId") long taskId, @Param("order") OrderBinding order,
                   @Param("actor") String actor);

    /**
     * 查询可继续派发的工业化组合成员。
     * @param comboId 组合 ID
     * @return 关联需求 ID
     */
    @Select("""
            select distinct i.file_id from sys_req_combo c join sys_req_combo_item i on i.combo_id = c.combo_id
            where c.combo_id = #{comboId} and c.status = '1' and isnull(c.del_flag, '0') = '0'
              and isnull(c.close_flag, '0') = '0'
            order by i.file_id
            """)
    List<String> comboFiles(@Param("comboId") String comboId);

    /**
     * 清空任务级开发需求条目。
     * @param taskId 任务 ID
     */
    @Delete("delete from sys_dev_task_requirement where task_id = #{taskId}")
    void clearRequirements(@Param("taskId") long taskId);

    /**
     * 写入任务级开发需求条目。
     * @param id 条目 ID
     * @param taskId 任务 ID
     * @param seqNo 条目顺序
     * @param content 需求内容
     * @param actor 创建账号
     */
    @Insert("""
            insert into sys_dev_task_requirement (requirement_id, task_id, seq_no, content, create_by, create_time)
            values (#{id}, #{taskId}, #{seqNo}, #{content}, #{actor}, getdate())
            """)
    void requirement(@Param("id") String id, @Param("taskId") long taskId, @Param("seqNo") int seqNo,
                     @Param("content") String content, @Param("actor") String actor);

    /**
     * 工业化参数单的组合及数据类型。
     * @author pigzhu
     */
    record OrderBinding(String paramId, String comboId, String dataType) {}
}

