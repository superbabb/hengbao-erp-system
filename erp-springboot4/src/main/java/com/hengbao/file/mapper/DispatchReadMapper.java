package com.hengbao.file.mapper;

import com.hengbao.file.domain.DispatchOverview;
import com.hengbao.file.domain.DispatchLine;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询需求派发总览，以及组级、组合级和人员级派发明细。
 * @author pigzhu
 */
@Mapper
public interface DispatchReadMapper {
    /**
     * 汇总已有派发或组合派发的需求，支持按文件名筛选。
     * @param fileName 可选的文件名关键字
     * @return 按最近派发时间排序的需求总览
     */
    @Select("""
            <script>
            select sf.file_id,
                   coalesce(fv.original_name, sf.file_name) as file_name,
                   sf.req_code,
                   sf.project_name,
                   sf.audit_status,
                   isnull(ag.assign_count, 0) + isnull(cb.combo_count, 0) as assign_count,
                   isnull(ag.group_count, 0) + isnull(cb.combo_count, 0) as group_count,
                   case when ag.last_assign_time is null then cb.combo_last
                        when cb.combo_last is null then ag.last_assign_time
                        when ag.last_assign_time &gt; cb.combo_last then ag.last_assign_time
                        else cb.combo_last end as last_assign_time
              from sys_file sf
              left join (
                  select file_id,
                         count(1) as assign_count,
                         sum(case when assign_level = 'group' then 1 else 0 end) as group_count,
                         max(assign_time) as last_assign_time
                    from sys_file_assign
                   group by file_id
              ) ag on ag.file_id = sf.file_id
              outer apply (
                  select count(1) as combo_count, max(c.assign_time) as combo_last
                    from sys_req_combo c
                    join sys_req_combo_item ci on ci.combo_id = c.combo_id
                   where ci.file_id = sf.file_id
                     and c.del_flag = '0'
                     and c.status in ('1', '2')
              ) cb
              left join (
                  select file_id, original_name from (
                      select file_id, original_name,
                             row_number() over (partition by file_id order by create_time desc) rn
                        from sys_file_version
                       where (delete_flag is null or delete_flag = '0')
                  ) v where v.rn = 1
              ) fv on fv.file_id = sf.file_id
             where (sf.delete_flag is null or sf.delete_flag = '0')
               and (sf.is_folder is null or sf.is_folder = '0')
               and (ag.file_id is not null or isnull(cb.combo_count, 0) &gt; 0)
            <if test="fileName != null and fileName != ''">
               and (coalesce(fv.original_name, sf.file_name) like concat('%', #{fileName}, '%')
                    or sf.file_name like concat('%', #{fileName}, '%'))
            </if>
             order by last_assign_time desc, sf.create_time desc
            </script>
            """)
    List<DispatchOverview> list(@Param("fileName") String fileName);

    /**
     * 批量查询组级派发及其人员和工序进度。
     * @param fileIds 非空需求表 ID 列表
     * @return 组级派发明细
     */
    @Select("""
            <script>
                select a.assign_id,
                       a.file_id,
                       a.group_code,
                       a.assign_by_name,
                       a.assign_time,
                       a.close_by_name,
                       a.close_time,
                       a.close_flag,
                       a.finish_time,
                       (select count(1) from sys_file_assign s
                         where s.parent_assign_id = a.assign_id
                           and s.assign_level in ('staff', 'rework')) as staff_count,
                       (select count(1) from sys_file_dev_process p
                          join sys_file_assign s on s.assign_id = p.assign_id
                         where s.parent_assign_id = a.assign_id
                           and s.assign_level in ('staff', 'rework')
                           and p.status not in ('2', '9')) as staff_open,
                       (select count(1) from sys_dev_task t
                         where
                      (t.del_flag is null or t.del_flag = '0')
                      and (t.source_assign_id = a.assign_id
                           or (not exists (select 1 from sys_file_assign sa
                                            where sa.assign_id = t.source_assign_id
                                              and sa.file_id = a.file_id
                                              and sa.group_code = a.group_code)
                               and t.group_code = a.group_code
                               and exists (select 1 from sys_dev_task_file tf
                                            where tf.task_id = t.task_id and tf.file_id = a.file_id)
                               and a.assign_time = (select max(a2.assign_time)
                                                      from sys_file_assign a2
                                                     where a2.file_id = a.file_id
                                                       and a2.group_code = a.group_code
                                                       and a2.assign_level = 'group')))
            ) as task_total,
                       (select count(1) from sys_dev_task t
                         where
                      (t.del_flag is null or t.del_flag = '0')
                      and (t.source_assign_id = a.assign_id
                           or (not exists (select 1 from sys_file_assign sa
                                            where sa.assign_id = t.source_assign_id
                                              and sa.file_id = a.file_id
                                              and sa.group_code = a.group_code)
                               and t.group_code = a.group_code
                               and exists (select 1 from sys_dev_task_file tf
                                            where tf.task_id = t.task_id and tf.file_id = a.file_id)
                               and a.assign_time = (select max(a2.assign_time)
                                                      from sys_file_assign a2
                                                     where a2.file_id = a.file_id
                                                       and a2.group_code = a.group_code
                                                       and a2.assign_level = 'group')))
                           and t.task_status &lt;&gt; '40') as task_open,
                       (select stuff((select ',' + lt.line_type
                                        from (select distinct t.line_type
                                                from sys_dev_task t
                                               where t.line_type is not null
                                                 and
                      (t.del_flag is null or t.del_flag = '0')
                      and (t.source_assign_id = a.assign_id
                           or (not exists (select 1 from sys_file_assign sa
                                            where sa.assign_id = t.source_assign_id
                                              and sa.file_id = a.file_id
                                              and sa.group_code = a.group_code)
                               and t.group_code = a.group_code
                               and exists (select 1 from sys_dev_task_file tf
                                            where tf.task_id = t.task_id and tf.file_id = a.file_id)
                               and a.assign_time = (select max(a2.assign_time)
                                                      from sys_file_assign a2
                                                     where a2.file_id = a.file_id
                                                       and a2.group_code = a.group_code
                                                       and a2.assign_level = 'group')))
            ) lt
                                       for xml path('')), 1, 1, '')) as task_lines,
                       (select top 1 t.develop_user_nick_name
                          from sys_dev_task t
                         where
                      (t.del_flag is null or t.del_flag = '0')
                      and (t.source_assign_id = a.assign_id
                           or (not exists (select 1 from sys_file_assign sa
                                            where sa.assign_id = t.source_assign_id
                                              and sa.file_id = a.file_id
                                              and sa.group_code = a.group_code)
                               and t.group_code = a.group_code
                               and exists (select 1 from sys_dev_task_file tf
                                            where tf.task_id = t.task_id and tf.file_id = a.file_id)
                               and a.assign_time = (select max(a2.assign_time)
                                                      from sys_file_assign a2
                                                     where a2.file_id = a.file_id
                                                       and a2.group_code = a.group_code
                                                       and a2.assign_level = 'group')))
                         order by t.create_time desc) as dev_user_nick_name
                  from sys_file_assign a
                 where a.assign_level = 'group'
                   and a.file_id in
                <foreach collection="fileIds" item="fid" open="(" separator="," close=")">
                    #{fid}
                </foreach>
                 order by a.file_id, a.assign_time asc
            </script>
            """)
    List<DispatchLine> groupLines(@Param("fileIds") List<String> fileIds);

    /**
     * 批量查询需求所关联的组合派发和任务进度。
     * @param fileIds 非空需求表 ID 列表
     * @return 组合级派发明细
     */
    @Select("""
            <script>
            select c.combo_id as assign_id,
                   ci.file_id,
                   c.group_code,
                   '0' as close_flag,
                   u.nick_name as assign_by_name,
                   c.assign_time,
                   c.combo_id,
                   m.file_name as combo_label,
                   c.elem_count as combo_elem_count,
                   c.status as combo_status,
                   (select top 1 d.develop_user_nick_name
                      from sys_dev_task d
                     where d.combo_id = c.combo_id
                       and (d.del_flag is null or d.del_flag = '0')
                     order by d.task_id desc) as dev_user_nick_name,
                   (select count(1) from sys_dev_task d
                     where d.combo_id = c.combo_id
                       and (d.del_flag is null or d.del_flag = '0')) as task_total,
                   (select count(1) from sys_dev_task d
                     where d.combo_id = c.combo_id
                       and (d.del_flag is null or d.del_flag = '0')
                       and d.task_status &lt;&gt; '40') as task_open
              from sys_req_combo c
              join sys_req_combo_item ci on ci.combo_id = c.combo_id
              left join sys_user u on u.user_name = c.assign_by
              outer apply (
                  select top 1 sf.file_name
                    from sys_req_combo_item i
                    join sys_file sf on sf.file_id = i.file_id
                   where i.combo_id = c.combo_id
                   order by i.elem_seq
              ) m
             where c.del_flag = '0'
               and c.status in ('1', '2')
               and ci.file_id in
            <foreach collection="fileIds" item="fid" open="(" separator="," close=")">
                #{fid}
            </foreach>
             order by ci.file_id, c.assign_time asc
            </script>
            """)
    List<DispatchLine> comboLines(@Param("fileIds") List<String> fileIds);

    /**
     * 查询指定需求的人员级派发记录。
     * @param fileId 需求表 ID
     * @return 按派发时间倒序排列的人员派发明细
     */
    @Select("""
            select assign_id, assign_level, file_id, group_code, dev_user_id, dev_user_nick_name,
                   assign_time, close_flag
            from sys_file_assign
            where file_id = #{fileId} and assign_level = 'staff'
              and dev_user_id is not null and upper_verify_time is null
            order by assign_time desc
            """)
    List<DispatchLine> staffLines(@Param("fileId") String fileId);
}
