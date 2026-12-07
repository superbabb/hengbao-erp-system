package com.hengbao.file.mapper;

import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.domain.DispatchCandidate;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询开发任务、派发候选、工序和任务历史。
 * @author pigzhu
 */
@Mapper
public interface DevTaskReadMapper {
    /**
     * 查询指定组的待分派需求及组合。
     * @param groupCode 派发组编码
     * @return 待分派列表
     */
    @Select("<script>" + PendingDispatchSql.BASE + PendingDispatchSql.ROWS + " order by b.assign_time desc </script>")
    @org.apache.ibatis.annotations.Results(@org.apache.ibatis.annotations.Result(column = "show_file_name", property = "fileName"))
    List<DispatchCandidate> pending(@Param("groupCode") String groupCode);

    /**
     * 查询指定任务的基本资料。
     * @param taskId 任务 ID
     * @return 任务记录
     */
    @Select("""
            <script>
                select task_id, task_no, order_no, project_name, project_id, project_type, category,
                       order_time, expect_finish_time, dispatch_expect_time, real_finish_time,
                       develop_user_id, develop_user_name, develop_user_nick_name,
                     task_status, group_code, process_code, line_type, worker_remark,
                    source_file_id, source_assign_id, accept_time, combo_id,
                       attach_path, attach_name, submit_remark,
                       verify_by, verify_name, verify_time, verify_remark,
                       close_by, close_time, remark,
                       create_by, create_time, update_by, update_time, del_flag
                from sys_dev_task
                where task_id = #{taskId}
            </script>
            """)
    DevTaskRow task(@Param("taskId") long taskId);

    /**
     * 按当前用户及工序状态查询本人任务。
     * @param userId 开发人员 ID
     * @param processStatus 可选工序状态
     * @param statusIn 逗号分隔的任务状态
     * @return 任务记录
     */
    @Select("""
            <script>
                select task_id, task_no, order_no, project_name, project_id, project_type, category,
                          order_time, expect_finish_time, dispatch_expect_time, real_finish_time,
                          develop_user_id, develop_user_name, develop_user_nick_name,
                        task_status, group_code, process_code, line_type, worker_remark,
                       source_file_id, source_assign_id, accept_time, combo_id,
                          attach_path, attach_name, submit_remark,
                          verify_by, verify_name, verify_time, verify_remark,
                          close_by, close_time, remark,
                          create_by, create_time, update_by, update_time, del_flag
                   from sys_dev_task
                where (del_flag is null or del_flag = '0')
                  and exists (
                      select 1 from sys_file_dev_process p
                       where p.task_id = sys_dev_task.task_id
                         and p.dev_user_id = #{userId}
                         <if test="processStatus != null and processStatus != ''">
                           and p.status = #{processStatus}
                         </if>
                  )
                  <if test="statusIn != null and statusIn != ''">
                    and task_status in
                    <foreach collection="statusIn.split(',')" item="st" open="(" separator="," close=")">#{st}</foreach>
                  </if>
                order by case when expect_finish_time is null then 1 else 0 end,
                         expect_finish_time asc,
                         task_id desc
            </script>
            """)
    List<DevTaskRow> mine(@Param("userId") long userId, @Param("processStatus") String processStatus,
                         @Param("statusIn") String statusIn);

    /**
     * 查询目标组有已提交工序的任务。
     * @param groupCodes 派发组列表
     * @return 待验收任务
     */
    @Select("""
            <script>
                select task_id, task_no, order_no, project_name, project_id, project_type, category,
                       order_time, expect_finish_time, dispatch_expect_time, real_finish_time,
                       develop_user_id, develop_user_name, develop_user_nick_name,
                       task_status, group_code, process_code, line_type, worker_remark,
                       source_file_id, source_assign_id, accept_time, combo_id,
                       attach_path, attach_name, submit_remark,
                       verify_by, verify_name, verify_time, verify_remark,
                       close_by, close_time, remark,
                       create_by, create_time, update_by, update_time, del_flag,
                       (select count(1) from sys_dev_task_file tf where tf.task_id = sys_dev_task.task_id)
                           as file_count
                  from sys_dev_task
                where task_status in ('20', '30')
                  and (del_flag is null or del_flag = '0')

                  and exists (select 1 from sys_file_dev_process p
                               where p.task_id = sys_dev_task.task_id
                                 and p.status = '1')

                 <if test="groupCodes != null and groupCodes.size() &gt; 0">
                   and group_code in
                   <foreach collection="groupCodes" item="gc" open="(" separator="," close=")">#{gc}</foreach>
                 </if>
                order by case when expect_finish_time is null then 1 else 0 end, expect_finish_time asc
            </script>
            """)
    List<DevTaskRow> upperVerify(@Param("groupCodes") List<String> groupCodes);

    /**
     * 按条件查询任务页。
     * @param query 含授权组、筛选及分页参数
     * @return 当前页的任务
     */
    @Select("""
            <script>
                select t.*, ld.latest_dev_nick_name, ld.latest_dev_user_name
                  from (
                    select task_id, task_no, order_no, project_name, project_id, project_type, category,
                       order_time, expect_finish_time, dispatch_expect_time, real_finish_time,
                       develop_user_id, develop_user_name, develop_user_nick_name,
                     task_status, group_code, process_code, line_type, worker_remark,
                    source_file_id, source_assign_id, accept_time, combo_id,
                       attach_path, attach_name, submit_remark,
                       verify_by, verify_name, verify_time, verify_remark,
                       close_by, close_time, remark,
                       create_by, create_time, update_by, update_time, del_flag
                from sys_dev_task
                  ) t

                  outer apply (
                      select top 1 coalesce(u.nick_name, p.dev_user_name) as latest_dev_nick_name,
                             p.dev_user_name as latest_dev_user_name
                        from sys_file_dev_process p
                        left join sys_user u on u.user_id = p.dev_user_id
                       where p.task_id = t.task_id
                         and p.dev_user_id is not null
                         and isnull(p.status, '') &lt;&gt; '9'
                       order by p.seq_no desc
                  ) ld
                <where>
                    and (del_flag is null or del_flag = '0')
                <if test="params.groupCodes != null and params.groupCodes.size() &gt; 0">
                    and group_code in
                    <foreach collection="params.groupCodes" item="gc" open="(" separator="," close=")">#{gc}</foreach>
                </if>
                <if test="params.keyword != null and params.keyword != ''">
                    and (task_no like concat('%', #{params.keyword}, '%')
                      or project_name like concat('%', #{params.keyword}, '%')
                      or order_no like concat('%', #{params.keyword}, '%'))
                </if>
                <if test="params.categories != null and params.categories.size() &gt; 0">
                    and category in
                    <foreach collection="params.categories" item="ct" open="(" separator="," close=")">#{ct}</foreach>
                </if>

                <if test="params.developUserId != null">
                    and exists (
                        select 1 from sys_file_dev_process pd
                         where pd.task_id = t.task_id
                           and pd.dev_user_id = #{params.developUserId}
                           and isnull(pd.status, '') &lt;&gt; '9'
                           and pd.seq_no = (select max(pd2.seq_no)
                                              from sys_file_dev_process pd2
                                             where pd2.task_id = t.task_id
                                               and pd2.dev_user_id is not null
                                               and isnull(pd2.status, '') &lt;&gt; '9')
                    )
                </if>

                <if test="params.finishBegin != null and params.finishBegin != ''">
                    and real_finish_time is not null
                    and real_finish_time &gt;= #{params.finishBegin}
                </if>
                <if test="params.finishEnd != null and params.finishEnd != ''">
                    and real_finish_time is not null
                    and real_finish_time &lt; dateadd(day, 1, #{params.finishEnd})
                </if>
                </where>

                <choose>
                    <when test="'expectAsc'.equals(params.sortBy)">
                        order by case when expect_finish_time is null then 1 else 0 end,
                                 expect_finish_time asc,
                                 task_id desc
                    </when>
                    <when test="'expectDesc'.equals(params.sortBy)">
                        order by case when expect_finish_time is null then 1 else 0 end,
                                 expect_finish_time desc,
                                 task_id desc
                    </when>
                    <otherwise>
                        order by case when task_status = '40' then 1 else 0 end,
                                 case when task_status = '40' then real_finish_time end desc,
                                 task_no desc,
                                 task_id desc
                    </otherwise>
                </choose>
                offset #{params.offset} rows fetch next #{params.limit} rows only
            </script>
            """)
    List<DevTaskRow> page(AdminQuery query);

    /**
     * 统计当前筛选范围的任务数。
     * @param query 含授权组和筛选参数
     * @return 任务总数
     */
    @Select("""
            <script>
                select count(1) from sys_dev_task t
                <where>
                    and (del_flag is null or del_flag = '0')
                <if test="params.groupCodes != null and params.groupCodes.size() &gt; 0">
                    and group_code in
                    <foreach collection="params.groupCodes" item="gc" open="(" separator="," close=")">#{gc}</foreach>
                </if>
                <if test="params.keyword != null and params.keyword != ''">
                    and (task_no like concat('%', #{params.keyword}, '%')
                      or project_name like concat('%', #{params.keyword}, '%')
                      or order_no like concat('%', #{params.keyword}, '%'))
                </if>
                <if test="params.categories != null and params.categories.size() &gt; 0">
                    and category in
                    <foreach collection="params.categories" item="ct" open="(" separator="," close=")">#{ct}</foreach>
                </if>

                <if test="params.developUserId != null">
                    and exists (
                        select 1 from sys_file_dev_process pd
                         where pd.task_id = t.task_id
                           and pd.dev_user_id = #{params.developUserId}
                           and isnull(pd.status, '') &lt;&gt; '9'
                           and pd.seq_no = (select max(pd2.seq_no)
                                              from sys_file_dev_process pd2
                                             where pd2.task_id = t.task_id
                                               and pd2.dev_user_id is not null
                                               and isnull(pd2.status, '') &lt;&gt; '9')
                    )
                </if>

                <if test="params.finishBegin != null and params.finishBegin != ''">
                    and real_finish_time is not null
                    and real_finish_time &gt;= #{params.finishBegin}
                </if>
                <if test="params.finishEnd != null and params.finishEnd != ''">
                    and real_finish_time is not null
                    and real_finish_time &lt; dateadd(day, 1, #{params.finishEnd})
                </if>
                </where>
            </script>
            """)
    long count(AdminQuery query);

    /**
     * 查询任务关联的需求文件。
     * @param taskId 任务 ID
     * @return 关联需求
     */
    @Select("""
            <script>
                select sf.file_id as fileId,
                       coalesce(fv.original_name, sf.file_name) as fileName,
                       sf.req_code as reqCode,
                       sf.audit_status as auditStatus
                  from sys_dev_task_file tf
                  join sys_file sf on sf.file_id = tf.file_id
                  left join (
                      select file_id, original_name from (
                          select file_id, original_name,
                                 row_number() over (partition by file_id order by create_time desc) rn
                            from sys_file_version
                           where (delete_flag is null or delete_flag = '0')
                      ) v where v.rn = 1
                  ) fv on fv.file_id = sf.file_id
                 where tf.task_id = #{taskId}
                 order by sf.create_time asc
            </script>
            """)
    List<Map<String, Object>> taskFiles(@Param("taskId") long taskId);

    /**
     * 搜索可以独立参与派发的需求。
     * @param keyword 可选的搜索词
     * @param groupCode 可选的派发组
     * @return 可用需求
     */
    @Select("""
            <script>
                select top 100
                       '' as assign_id, sf.file_id, '' as version_id, '' as group_code, '' as line_type,
                       '' as assign_by_name, null as assign_time,
                       sf.req_code, sf.project_name, sf.project_id, sf.current_path,
                       coalesce(fv.original_name, sf.file_name) as file_name,
                       '' as assigned_groups,
                       /*
                         该表在本组是否已有未结单任务。
                         临时派单按组计算：本组在做的排除掉，其他组在做不影响本组选表。
                       */
                       case when exists (select 1 from sys_dev_task_file tf
                                           join sys_dev_task t on t.task_id = tf.task_id
                                          where tf.file_id = sf.file_id
                                            and t.task_status &lt;&gt; '40'
                                            and (t.del_flag is null or t.del_flag = '0')
                                            <if test="groupCode != null and groupCode != ''">
                                            and t.group_code = #{groupCode}
                                            </if>)
                            then '1' else '0' end as in_progress
                  from sys_file sf
                  left join (
                      select file_id, original_name from (
                          select file_id, original_name,
                                 row_number() over (partition by file_id order by create_time desc) rn
                            from sys_file_version
                           where (delete_flag is null or delete_flag = '0')
                      ) t where t.rn = 1
                  ) fv on fv.file_id = sf.file_id
                 where (sf.delete_flag is null or sf.delete_flag = '0')
                   and sf.is_folder = '0'

                   and sf.audit_status in ('40','50','60')

                   <if test="groupCode != null and groupCode != ''">
                   and not exists (select 1 from sys_dev_task_file tf2
                                     join sys_dev_task t2 on t2.task_id = tf2.task_id
                                    where tf2.file_id = sf.file_id
                                      and t2.task_status &lt;&gt; '40'
                                      and t2.group_code = #{groupCode}
                                      and (t2.del_flag is null or t2.del_flag = '0'))
                   </if>

                   <if test='groupCode != null and groupCode == "industrial"'>
                   and not exists (select 1 from sys_req_combo_item ci
                                     join sys_req_combo c on c.combo_id = ci.combo_id
                                    where ci.file_id = sf.file_id
                                      and c.del_flag = '0')
                   </if>
                   <if test="keyword != null and keyword != ''">
                     and (sf.file_name like '%' + #{keyword} + '%'
                          or sf.project_name like '%' + #{keyword} + '%'
                          or sf.req_code like '%' + #{keyword} + '%')
                   </if>
                 order by sf.update_time desc
            </script>
            """)
    List<DispatchCandidate> search(@Param("keyword") String keyword, @Param("groupCode") String groupCode);

    /**
     * 搜索可加入指定任务的有效需求。
     * @param taskId 任务 ID
     * @param lineType 当前支线
     * @param keyword 搜索词
     * @return 可挂接需求列表
     */
    @Select("""
            <script>
                select top 50
                       '' as assign_id, sf.file_id, '' as version_id, '' as group_code, '' as line_type,
                       '' as assign_by_name, null as assign_time,
                       sf.req_code,
                       coalesce(sp.project_name, sf.project_name) as project_name,
                       sf.project_id, sf.current_path,
                       coalesce(fv.original_name, sf.file_name) as file_name,
                       '' as assigned_groups,
                       '0' as in_progress
                  from sys_file sf
                  left join sys_project sp
                         on sp.project_id = sf.project_id
                        and (sp.del_flag is null or sp.del_flag = '0')
                  left join (
                      select file_id, original_name from (
                          select file_id, original_name,
                                 row_number() over (partition by file_id order by create_time desc) rn
                            from sys_file_version
                           where (delete_flag is null or delete_flag = '0')
                      ) t where t.rn = 1
                  ) fv on fv.file_id = sf.file_id
                 where (sf.delete_flag is null or sf.delete_flag = '0')
                   and sf.is_folder = '0'
                   and sf.audit_status &gt;= '40'
                   and not exists (select 1 from sys_dev_task_file tf
                                    where tf.task_id = #{taskId} and tf.file_id = sf.file_id)
                   and not exists (select 1 from sys_dev_task_file tf2
                                     join sys_dev_task t2 on t2.task_id = tf2.task_id
                                    where tf2.file_id = sf.file_id
                                      and t2.line_type = #{lineType}
                                      and t2.task_status &lt;&gt; '40'
                                      and t2.task_id &lt;&gt; #{taskId}
                                      and (t2.del_flag is null or t2.del_flag = '0'))
                   <if test="keyword != null and keyword != ''">
                     and (sf.file_name like '%' + #{keyword} + '%'
                          or sf.project_name like '%' + #{keyword} + '%'
                          or sp.project_name like '%' + #{keyword} + '%'
                          or sf.req_code like '%' + #{keyword} + '%')
                   </if>
                 order by sf.update_time desc
            </script>
            """)
    List<DispatchCandidate> attachable(@Param("taskId") long taskId, @Param("lineType") String lineType,
                                       @Param("keyword") String keyword);

    /**
     * 查询同项目可选的其他需求。
     * @param projectId 项目 ID
     * @param excludeFileId 可选的排除文件 ID
     * @return 可选需求
     */
    @Select("""
            <script>
                select
                       '' as assign_id, sf.file_id, '' as version_id, '' as group_code, '' as line_type,
                       '' as assign_by_name, null as assign_time,
                       sf.req_code, sf.project_name, sf.project_id, sf.current_path,
                       coalesce(fv.original_name, sf.file_name) as file_name,
                       '' as assigned_groups,
                       case when exists (select 1 from sys_dev_task_file tf
                                           join sys_dev_task t on t.task_id = tf.task_id
                                          where tf.file_id = sf.file_id
                                            and t.task_status &lt;&gt; '40'
                                            and (t.del_flag is null or t.del_flag = '0'))
                            then '1' else '0' end as in_progress
                  from sys_file sf
                  left join (
                      select file_id, original_name from (
                          select file_id, original_name,
                                 row_number() over (partition by file_id order by create_time desc) rn
                            from sys_file_version
                           where (delete_flag is null or delete_flag = '0')
                      ) t where t.rn = 1
                  ) fv on fv.file_id = sf.file_id
                 where (sf.delete_flag is null or sf.delete_flag = '0')
                   and sf.is_folder = '0'
                   and sf.audit_status in ('40','60')
                   and sf.project_id = #{projectId}
                   <if test="excludeFileId != null and excludeFileId != ''">
                     and sf.file_id &lt;&gt; #{excludeFileId}
                   </if>
                 order by sf.update_time desc
            </script>
            """)
    List<DispatchCandidate> archived(@Param("projectId") String projectId,
                                     @Param("excludeFileId") String excludeFileId);

    /**
     * 查询指定任务的工序。
     * @param taskId 任务 ID
     * @return 任务工序
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type,
                       p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_user_id, p.dev_user_name, p.dev_finish_time, p.dev_remark,
                       p.verify_by, p.verify_name, p.verify_time, p.verify_remark, p.package_name,
                       p.create_by, p.create_time,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process p
                  left join sys_user u on u.user_id = p.dev_user_id
                where p.task_id = #{taskId}
                order by p.seq_no asc
            </script>
            """)
    List<DevProcessRow> taskProcesses(@Param("taskId") long taskId);

    /**
     * 批量查询任务关联工序。
     * @param taskIds 非空任务 ID 批次
     * @return 工序记录
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type,
                       p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_user_id, p.dev_user_name, p.dev_finish_time, p.dev_remark,
                       p.verify_by, p.verify_name, p.verify_time, p.verify_remark, p.package_name,
                       p.create_by, p.create_time,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process p
                  left join sys_user u on u.user_id = p.dev_user_id
                where p.task_id in
                <foreach collection="taskIds" item="tid" open="(" separator="," close=")">#{tid}</foreach>
                order by p.task_id, p.seq_no asc
            </script>
            """)
    List<DevProcessRow> processes(@Param("taskIds") List<Long> taskIds);

    /**
     * 查询需求关联的工序。
     * @param fileId 需求 ID
     * @return 需求工序
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type,
                       p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_user_id, p.dev_user_name, p.dev_finish_time, p.dev_remark,
                       p.verify_by, p.verify_name, p.verify_time, p.verify_remark, p.package_name,
                       p.create_by, p.create_time,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process p
                  left join sys_user u on u.user_id = p.dev_user_id
                where p.file_id = #{fileId}
                order by p.line_type, p.seq_no
            </script>
            """)
    List<DevProcessRow> fileProcesses(@Param("fileId") String fileId);

    /**
     * 查询全部数据组接收工序。
     * @return 数据组工序
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type,
                       p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_user_id, p.dev_user_name, p.dev_finish_time, p.dev_remark,
                       p.verify_by, p.verify_name, p.verify_time, p.verify_remark, p.package_name,
                       p.create_by, p.create_time,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process p
                  left join sys_user u on u.user_id = p.dev_user_id
                where p.line_type = 'data'
                  and p.process_code is not null
                order by p.create_time desc
            </script>
            """)
    List<DevProcessRow> dataProcesses();

    /**
     * 获取指定的当前工序。
     * @param processId 工序 ID
     * @return 工序记录
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type,
                       p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_user_id, p.dev_user_name, p.dev_finish_time, p.dev_remark,
                       p.verify_by, p.verify_name, p.verify_time, p.verify_remark, p.package_name,
                       p.create_by, p.create_time,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process p
                  left join sys_user u on u.user_id = p.dev_user_id
                where p.process_id = #{processId}
            </script>
            """)
    DevProcessRow process(@Param("processId") String processId);

    /**
     * 查询本人及所属自助组可办理的工序。
     * @param userId 用户 ID
     * @param status 可选工序状态
     * @param groupCodes 当前成员组
     * @return 本人可处理的工序
     */
    @Select("""
            <script>
                select p.process_id, p.file_id, p.assign_id, p.task_id, p.line_type, p.process_code, p.process_name,
                       p.seq_no, p.need_attach, p.status, p.attach_path, p.attach_name,
                       p.dev_remark, p.dev_finish_time, p.verify_remark, p.dev_user_name, p.package_name,
                       sf.req_code, sf.project_name, sf.current_path,
                       t.task_no,
                       coalesce(fv.original_name, sf.file_name) as file_name
                from sys_file_dev_process p
                join sys_file sf on sf.file_id = p.file_id
                join sys_file_assign a on a.assign_id = p.assign_id
                /* 任务编号：任务体系的工序才有；旧数据 / 数据组无任务，为 null */
                left join sys_dev_task t on t.task_id = p.task_id

                left join (
                    select file_id, original_name from (
                        select file_id, original_name,
                               row_number() over (partition by file_id order by create_time desc) rn
                          from sys_file_version
                         where (delete_flag is null or delete_flag = '0')
                    ) t where t.rn = 1
                ) fv on fv.file_id = sf.file_id
                where (
                    p.dev_user_id = #{devUserId}

                    <if test="groupCodes != null and groupCodes.size() &gt; 0">
                        or (
                            p.dev_user_id is null
                            and a.group_code in
                            <foreach collection="groupCodes" item="gc" open="(" separator="," close=")">#{gc}</foreach>
                        )
                    </if>
                )
                <if test="status != null and status != ''">
                    and p.status = #{status}
                </if>

                and not exists (select 1 from sys_ind_prod_task b
                                  join sys_ind_param ip on ip.param_id = b.param_id
                                 where b.task_id = p.task_id and ip.status = '1')
                order by p.create_time desc, p.line_type, p.seq_no
            </script>
            """)
    List<DevProcessRow> myProcesses(@Param("devUserId") long userId, @Param("status") String status,
                                    @Param("groupCodes") List<String> groupCodes);

    /**
     * 按接收状态查询数据组收取台账。
     * @param done 1 为已接收，0 为待接收
     * @return 数据接收台账
     */
    @Select("""
            <script>
                select p.file_id                              as fileId,
                       p.assign_id                            as assignId,
                       a.version_id                           as versionId,
                       sf.req_code                            as reqCode,
                       sf.project_name                        as projectName,
                       sf.current_path                        as currentPath,
                       coalesce(fv.original_name, sf.file_name) as fileName,
                       p.process_code                         as processCode,
                       p.status                               as processStatus,
                       p.dev_finish_time                      as devFinishTime,
                       p.verify_time                          as verifyTime,
                       p.create_time                          as createTime
                  from sys_file_dev_process p
                  left join sys_file_assign a on a.assign_id = p.assign_id
                  left join sys_file sf on sf.file_id = p.file_id
                  left join sys_file_version fv on fv.version_id = a.version_id
                 where p.line_type = 'data'
                   and ((#{done} = '1' and p.status = '2')
                     or (#{done} = '0' and p.status &lt;&gt; '2'))
                 order by p.create_time desc
            </script>
            """)
    List<Map<String, Object>> dataLines(@Param("done") String done);

    /**
     * 查询历次返工保留的工序快照。
     * @param taskId 任务 ID
     * @return 按轮次排列的历史工序
     */
    @Select("""
            <script>
                select h.hist_id, h.process_id, h.file_id, h.assign_id, h.task_id, h.line_type,
                       h.process_code, h.process_name, h.seq_no, h.need_attach, h.status,
                       h.attach_path, h.attach_name, h.dev_user_id, h.dev_user_name,
                       h.dev_finish_time, h.dev_remark,
                       h.verify_by, h.verify_name, h.verify_time, h.verify_remark,
                       h.create_by, h.create_time,
                       h.archived_by, h.archived_time, h.archived_reason,
                       h.rework_round, h.archived_task_no,
                       u.nick_name as dev_user_nick_name
                  from sys_file_dev_process_hist h
                  left join sys_user u on u.user_id = h.dev_user_id
                 where h.task_id = #{taskId}
                 order by case when h.rework_round is null then 0 else h.rework_round end asc,
                          h.seq_no asc,
                          h.hist_id asc
            </script>
            """)
    List<Map<String, Object>> history(@Param("taskId") long taskId);

    /**
     * 查询任务变更日志。
     * @param taskId 任务 ID
     * @return 最近优先的变更日志
     */
    @Select("""
            <script>
                select log_id, task_id, task_no, change_type, before_json, after_json, changed_by, changed_time
                  from sys_dev_task_change_log
                 where task_id = #{taskId}
                 order by changed_time desc, log_id desc
            </script>
            """)
    List<Map<String, Object>> changes(@Param("taskId") long taskId);

    /**
     * 查询关联需求的最新未结单任务。
     * @param fileId 需求 ID
     * @param lineType 工序线编码
     * @return 已关联的未结单任务 ID
     */
    @Select("""
            select top (1) t.task_id from sys_dev_task t join sys_dev_task_file f on f.task_id = t.task_id
            where f.file_id = #{fileId} and t.line_type = #{lineType}
              and t.task_status != '40' and coalesce(t.del_flag, '0') = '0'
            order by t.create_time desc, t.task_id desc
                        """)
    Long openTask(@Param("fileId") String fileId, @Param("lineType") String lineType);

    /**
     * 查询当前可见的开发任务。
     * @param userId 当前用户 ID
     * @param admin 是否为系统管理员
     * @param groups 当前用户负责的组
     * @param states 指定任务状态
     * @return 开发任务列表
     */
    @Select("""
            <script>
            select t.* from sys_dev_task t
            where coalesce(t.del_flag, '0') = '0'
              and (#{admin} = 1 or t.develop_user_id = #{userId}
                or exists (select 1 from sys_file_dev_process p where p.task_id = t.task_id and p.dev_user_id = #{userId})
                <if test="groups != null and groups.size() > 0">
                    or t.group_code in
                    <foreach collection="groups" item="group" open="(" separator="," close=")">#{group}</foreach>
                </if>
              )
              <if test="states != null and states.size() > 0">
                  and t.task_status in
                  <foreach collection="states" item="state" open="(" separator="," close=")">#{state}</foreach>
              </if>
            order by case when t.expect_finish_time is null then 1 else 0 end, t.expect_finish_time, t.task_id desc
            </script>
            """)
    List<DevTaskRow> visibleTasks(@Param("userId") long userId, @Param("admin") boolean admin,
                                  @Param("groups") List<String> groups, @Param("states") List<String> states);

    /**
     * 查询组合、派发或需求范围匹配的最近任务。
     * @param line 工序线编码
     * @param fileId 可选的需求 ID
     * @param comboId 可选的组合 ID
     * @param assignId 可选的源派发 ID
     * @return 未结单优先的最近任务
     */
    @Select("""
            <script>
            select top (1) t.* from sys_dev_task t
            where t.line_type = #{line} and coalesce(t.del_flag, '0') = '0'
              <choose>
                  <when test="comboId != null">and t.combo_id = #{comboId}</when>
                  <otherwise>
                      <if test="assignId != null">and t.source_assign_id = #{assignId}</if>
                      and exists (select 1 from sys_dev_task_file f where f.task_id = t.task_id and f.file_id = #{fileId})
                  </otherwise>
              </choose>
            order by case when t.task_status = '40' then 1 else 0 end, t.create_time desc, t.task_id desc
            </script>
            """)
    DevTaskRow latestTask(@Param("line") String line, @Param("fileId") String fileId, @Param("comboId") String comboId,
                          @Param("assignId") String assignId);

    /**
     * 查询工业化单指定的数据类型。
     * @param id 工业化参数单 ID
     * @return 数据类型
     */
    @Select("select data_type from sys_ind_param where param_id = #{id}")
    String paramDataType(@Param("id") String id);

    /**
     * 查询任务绑定的工业化数据类型。
     * @param taskId 任务 ID
     * @return 数据类型
     */
    @Select("select top (1) data_type from sys_ind_prod_task where task_id = #{taskId} order by create_time desc")
    String taskDataType(@Param("taskId") long taskId);

    /**
     * 查询日期编号前缀下的最大序号。
     * @param prefix 任务编号前缀
     * @return 已分配的最大序号
     */
    @Select("""
            select coalesce(max(try_cast(substring(task_no, len(#{prefix}) + 1, 20) as int)), 0)
            from sys_dev_task where task_no like concat(#{prefix}, '%')
            """)
    int maxTaskSequence(@Param("prefix") String prefix);

    /**
     * 查询任务级的开发需求条目。
     * @param taskId 任务 ID
     * @return 按序号排列的需求条目
     */
    @Select("select content from sys_dev_task_requirement where task_id = #{taskId} order by seq_no")
    List<String> taskRequirements(@Param("taskId") long taskId);

    /**
     * 查询文件级的开发需求条目。
     * @param fileId 需求 ID
     * @return 按序号排列的需求条目
     */
    @Select("select content from file_requirement_item where file_id = #{fileId} order by seq_no")
    List<String> fileRequirements(@Param("fileId") String fileId);

    /**
     * 按项目查询已有的需求条目。
     * @param projectId 项目 ID
     * @return 有效文件的需求条目
     */
    @Select("select i.content from file_requirement_item i join sys_file f on f.file_id = i.file_id "
            + "where f.project_id = #{projectId} and coalesce(f.delete_flag, '0') = '0' order by f.file_id, i.seq_no")
    List<String> projectRequirements(@Param("projectId") String projectId);

    /**
     * 查询待分配人员的组派发。
     * @param groupCode 派发组编码
     * @return 待分配人员的组派发列表
     */
    @Select("""
            <script>
            select a.assign_id, a.file_id, a.version_id, a.group_code, a.assign_by_name, a.assign_time,
                   sf.req_code, sf.project_name, sf.current_path,
                   coalesce(fv.original_name, sf.file_name) as file_name,
                   '' as assigned_groups
            from sys_file_assign a
            join sys_file sf on sf.file_id = a.file_id
            left join (
                select file_id, original_name from (
                    select file_id, original_name,
                           row_number() over (partition by file_id order by create_time desc) rn
                      from sys_file_version
                     where (delete_flag is null or delete_flag = '0')
                ) t where t.rn = 1
            ) fv on fv.file_id = sf.file_id
            where a.assign_level = 'group'
              and a.group_code = #{groupCode}
              and (a.close_flag is null or a.close_flag = '0')
              and sf.audit_status = '50'
              and not exists (
                  select 1 from sys_file_assign s
                   where s.file_id = a.file_id
                     and s.assign_level = 'staff'
                     and s.parent_assign_id = a.assign_id
              )
            order by a.assign_time
            </script>
            """)
    List<DispatchCandidate> pendingStaff(@Param("groupCode") String groupCode);

    /**
     * 查询尚有未开始工序的系统线任务。
     * @param groupCode 派发组编码
     * @return 尚有未开始工序的系统线任务列表
     */
    @Select("""
            <script>
            select t.task_id, t.task_no, t.group_code, t.line_type,
                   cast(null as varchar(64)) as assign_id,
                   t.source_file_id as file_id,
                   p.process_id, p.process_name, p.dev_user_id, p.dev_user_name,
                   /*
                     该工序编码下所有未开始工序的开发人员。追加表时可为新表另选人，
                     同一编码可能分属多人，全部列出以免混合状态看不出来。
                   */
                   stuff((select distinct N'、' + isnull(u2.nick_name, cast(p2.dev_user_name as nvarchar(64)))
                            from sys_file_dev_process p2
                            left join sys_user u2 on u2.user_id = p2.dev_user_id
                           where p2.task_id = t.task_id
                             and p2.process_code = p.process_code
                             and p2.status = '0'
                           for xml path(''), type).value('.', 'nvarchar(max)'), 1, 1, '') as dev_user_nick_name,
                   (select count(distinct p3.dev_user_id) from sys_file_dev_process p3
                     where p3.task_id = t.task_id
                       and p3.process_code = p.process_code
                       and p3.status = '0') as dev_user_count,
                   /*
                     项目名优先取任务上的 t.project_name：无需求表任务、
                     或 source_file_id 已被置空的历史任务，靠 sf.project_name 会直接变空。
                   */
                   sf.req_code,
                   coalesce(nullif(sf.project_name, ''), t.project_name) as project_name,
                   sf.current_path,
                   coalesce(fv.original_name, sf.file_name, t.project_name) as file_name,
                   (select count(1) from sys_dev_task_file tf where tf.task_id = t.task_id)
                       as task_file_count,
                   '' as assigned_groups
            from sys_dev_task t
            cross apply (
                select top 1 p.process_id, p.process_name, p.process_code, p.dev_user_id, p.dev_user_name
                  from sys_file_dev_process p
                 where p.task_id = t.task_id
                   and p.status = '0'
                   and p.dev_user_id is not null
                 order by p.create_time, p.process_id
            ) p
            left join sys_file sf on sf.file_id = t.source_file_id
            left join (
                select file_id, original_name from (
                    select file_id, original_name,
                           row_number() over (partition by file_id order by create_time desc) rn
                      from sys_file_version
                     where (delete_flag is null or delete_flag = '0')
                ) v where v.rn = 1
            ) fv on fv.file_id = t.source_file_id
            where t.task_status = '20'
              and (t.del_flag is null or t.del_flag = '0')
              and t.group_code = #{groupCode}
            order by t.create_time desc
            </script>
            """)
    List<DispatchCandidate> reassignSystem(@Param("groupCode") String groupCode);

    /**
     * 查询可替换当前开发人员的工序。
     * @param lineTypes 工序线编码列表
     * @return 可替换当前开发人员的工序列表
     */
    @Select("""
            <script>
            select p.process_id, p.process_name, p.file_id, p.line_type,
                   p.task_id,
                   p.dev_user_id, p.dev_user_name,
                   sf.req_code, sf.project_name, sf.current_path,
                   coalesce(fv.original_name, sf.file_name) as file_name
            from sys_file_dev_process p
            join sys_file sf on sf.file_id = p.file_id
            left join (
                select file_id, original_name from (
                    select file_id, original_name,
                           row_number() over (partition by file_id order by create_time desc) rn
                      from sys_file_version
                     where (delete_flag is null or delete_flag = '0')
                ) t where t.rn = 1
            ) fv on fv.file_id = sf.file_id
            where p.status = '0'
              and p.dev_user_id is not null
              and sf.audit_status = '50'
              and p.line_type in
              <foreach collection="lineTypes" item="lt" open="(" separator="," close=")">#{lt}</foreach>
            order by p.create_time desc
            </script>
            """)
    List<DispatchCandidate> reassignProcesses(@Param("lineTypes") List<String> lineTypes);

    /**
     * 查询已经完成的系统线任务。
     * @param groupCode 派发组编码
     * @return 已经完成的系统线任务列表
     */
    @Select("""
            <script>
            select t.task_id, t.task_no, t.line_type, t.group_code,
                   cast(null as varchar(64)) as assign_id,
                   t.source_file_id as file_id,
                   t.develop_user_id as dev_user_id,
                   t.develop_user_name as dev_user_name,
                   t.develop_user_nick_name as dev_user_nick_name,
                   sf.req_code, t.project_name, sf.current_path,
                   coalesce(fv.original_name, sf.file_name) as file_name,
                   (select count(1) from sys_dev_task_file tf where tf.task_id = t.task_id)
                       as task_file_count,
                   '' as assigned_groups
            from sys_dev_task t
            left join sys_file sf on sf.file_id = t.source_file_id
            left join (
                select file_id, original_name from (
                    select file_id, original_name,
                           row_number() over (partition by file_id order by create_time desc) rn
                      from sys_file_version
                     where (delete_flag is null or delete_flag = '0')
                ) t where t.rn = 1
            ) fv on fv.file_id = t.source_file_id
            where t.task_status = '40'
              and (t.del_flag is null or t.del_flag = '0')
              and t.group_code = #{groupCode}
              and exists (select 1 from sys_file_dev_process p where p.task_id = t.task_id)
            order by t.close_time desc
            </script>
            """)
    List<DispatchCandidate> reworkSystem(@Param("groupCode") String groupCode);

    /**
     * 查询已有可返工工序的工业化任务。
     * @param groupCode 派发组编码
     * @return 已有可返工工序的工业化任务列表
     */
    @Select("""
            <script>
            select t.task_id, t.task_no, t.line_type, t.group_code,
                   cast(null as varchar(64)) as assign_id,
                   t.source_file_id as file_id,
                   t.develop_user_id as dev_user_id,
                   t.develop_user_name as dev_user_name,
                   t.develop_user_nick_name as dev_user_nick_name,
                   /* 同上：项目名以任务上存的为准，需求行缺失时不变空 */
                   sf.req_code,
                   coalesce(nullif(sf.project_name, ''), t.project_name) as project_name,
                   sf.current_path,
                   coalesce(fv.original_name, sf.file_name, t.project_name) as file_name,
                   stuff((select N'、' + nm from (
                              select distinct coalesce(fv2.original_name, sf2.file_name) as nm
                                from sys_dev_task_file tf
                                join sys_file sf2 on sf2.file_id = tf.file_id
                                outer apply (select top 1 v.original_name
                                               from sys_file_version v
                                              where v.file_id = sf2.file_id
                                                and (v.delete_flag is null or v.delete_flag = '0')
                                              order by v.create_time desc) fv2
                               where tf.task_id = t.task_id
                                 and coalesce(fv2.original_name, sf2.file_name) is not null
                          ) x for xml path(''), type
                         ).value('.', 'nvarchar(max)'), 1, 1, '') as file_names,
                   '' as assigned_groups
            from sys_dev_task t
            left join sys_file sf on sf.file_id = t.source_file_id
            left join (
                select file_id, original_name from (
                    select file_id, original_name,
                           row_number() over (partition by file_id order by create_time desc) rn
                      from sys_file_version
                     where (delete_flag is null or delete_flag = '0')
                ) t where t.rn = 1
            ) fv on fv.file_id = t.source_file_id
            where t.group_code = #{groupCode}
              and (t.del_flag is null or t.del_flag = '0')
              and t.task_status in ('20', '30', '40')
              and exists (select 1 from sys_file_dev_process p
                           where p.task_id = t.task_id and p.status = '2')
            order by case when t.task_status = '40' then 1 else 0 end, t.task_no desc
            </script>
            """)
    List<DispatchCandidate> reworkIndustrial(@Param("groupCode") String groupCode);

    /**
     * 管理视图的筛选及分页参数。
     * @author pigzhu
     */
    record AdminQuery(Map<String, Object> params) {}
}
