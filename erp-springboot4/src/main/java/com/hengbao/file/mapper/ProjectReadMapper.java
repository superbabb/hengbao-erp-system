package com.hengbao.file.mapper;

import com.hengbao.file.domain.ProjectOverview;
import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 聚合项目的需求和任务数量，并查询需求派发情况和项目汇总状态。
 * @author pigzhu
 */
@Mapper
public interface ProjectReadMapper {
    /**
     * 查找最近更新及名称匹配的项目，并带回已有任务资料。
     * @param keyword 可选项目名称
     * @return 局部匹配项目，精确命中优先
     */
    @Select("""
            with candidates as (
                select top (70) project_id, project_name, create_time from sys_project
                where isnull(del_flag, '0') = '0' and project_name like concat('%', #{keyword}, '%')
                order by case when project_name = #{keyword} then 0 else 1 end, create_time desc, project_id
            )
            select p.project_id, p.project_name, f.file_count, f.last_assign_time, a.task_count,
                   t.project_type, t.category, t.order_no
            from candidates p
            outer apply (select count(*) as file_count, max(update_time) as last_assign_time
                          from sys_file f where f.project_id = p.project_id and isnull(f.delete_flag, '0') = '0'
                            and isnull(f.is_folder, '0') = '0') f
            outer apply (select count(*) as task_count from sys_dev_task t where t.project_id = p.project_id
                            and t.line_type = 'system' and isnull(t.del_flag, '0') = '0') a
            outer apply (select top (1) project_type, category, order_no from sys_dev_task t
                          where t.project_id = p.project_id and isnull(t.del_flag, '0') = '0'
                          order by create_time desc, task_id desc) t
            order by case when p.project_name = #{keyword} then 0 else 1 end, p.create_time desc, p.project_id
            """)
    List<ProjectOverview> search(@Param("keyword") String keyword);

    /**
     * 按项目名称查询项目，并聚合需求数、任务数和状态。
     * @param projectName 可选的项目名关键字
     * @return 项目概览列表
     */
    @Select("""
            <script>
            select p.project_id, p.project_name, p.del_flag, p.create_by, p.create_time,
                   p.update_by, p.update_time, p.remark,
                   isnull(f.file_count, 0)    as file_count,
                   isnull(f.done_count, 0)    as done_count,
                   isnull(f.unknown_count, 0) as unknown_count,
                   f.project_status,
                   isnull(t.task_count, 0)    as task_count
              from sys_project p
              left join (
                  select project_id,
                         count(1) as file_count,
                         sum(case when audit_status = '60' then 1 else 0 end) as done_count,
                         sum(case when audit_status is null then 1 else 0 end) as unknown_count,
                         case
                           when count(1) = 0 then null
                           when sum(case when audit_status = '60' then 1 else 0 end) = count(1) then '60'
                           when min(coalesce(audit_status, '40')) &gt;= '50' then '50'
                           else min(coalesce(audit_status, '40'))
                         end as project_status
                    from sys_file
                   where project_id is not null
                     and (delete_flag is null or delete_flag = '0')
                     and (is_folder is null or is_folder = '0')
                   group by project_id
              ) f on f.project_id = p.project_id
              left join (
                  select project_id, count(1) as task_count
                    from sys_dev_task
                   where project_id is not null
                     and (del_flag is null or del_flag = '0')
                   group by project_id
              ) t on t.project_id = p.project_id
             where (p.del_flag is null or p.del_flag = '0')
            <if test="projectName != null and projectName != ''">
               and p.project_name like concat('%', #{projectName}, '%')
            </if>
             order by p.create_time desc
            </script>
            """)
    List<ProjectOverview> list(@Param("projectName") String projectName);

    /**
     * 查询项目内有效需求并计算指定组的派发标记。
     * @param projectId 项目 ID
     * @param groupCode 用于判断需求是否已派发的组编码
     * @return 按创建时间排序的需求及派发标记
     */
    @Select("""
            <script>
            select f.file_id as fileId,
                   f.file_name as fileName,
                   f.req_code as reqCode,
                   f.audit_status as auditStatus,
                   case when exists (
                       select 1 from sys_dev_task_file tf
                         join sys_dev_task t on t.task_id = tf.task_id
                        where tf.file_id = f.file_id
                          and t.group_code = #{groupCode}
                          and (t.del_flag is null or t.del_flag = '0')
                   ) then 1 else 0 end as dispatched
              from sys_file f
             where f.project_id = #{projectId}
               and (f.delete_flag is null or f.delete_flag = '0')
               and (f.is_folder is null or f.is_folder = '0')
             order by f.create_time asc
            </script>
            """)
    List<Map<String, Object>> files(@Param("projectId") String projectId, @Param("groupCode") String groupCode);

    /**
     * 按项目内的需求汇总完成情况和项目状态。
     * @param projectId 项目 ID
     * @return 需求总数、完成数、状态未知数和项目状态
     */
    @Select("""
            <script>
            select count(1) as fileCount,
                   sum(case when audit_status = '60' then 1 else 0 end) as doneCount,
                   sum(case when audit_status is null then 1 else 0 end) as unknownCount,
                   case
                     when count(1) = 0 then null
                     when sum(case when audit_status = '60' then 1 else 0 end) = count(1) then '60'
                     when min(coalesce(audit_status, '40')) &gt;= '50' then '50'
                     else min(coalesce(audit_status, '40'))
                   end as projectStatus
              from sys_file
             where project_id = #{projectId}
               and (delete_flag is null or delete_flag = '0')
               and (is_folder is null or is_folder = '0')
            </script>
            """)
    Map<String, Object> status(@Param("projectId") String projectId);
}
