package com.hengbao.file.mapper;

/**
 * 供待派发列表和首页待办统计共用的查询。
 * @author pigzhu
 */
final class PendingDispatchSql {
    static final String BASE = """
            with base as (
                select a.assign_id, a.file_id, a.version_id, a.group_code, a.line_type,
                       a.assign_by_name, a.assign_time,
                       sf.req_code, sf.project_name, sf.current_path, sf.project_id,
                       /*
                         工业化组按本行的版本取表名：新旧版本并行时各显示自己那一版，
                         否则两行都是同一个名字，分不清是哪个版本。
                         其余组保持原口径，显示最新版本名。
                       */
                       case when a.group_code = 'industrial'
                            then coalesce(ver.original_name, fv.original_name, sf.file_name)
                            else coalesce(fv.original_name, sf.file_name) end as show_file_name,
                       '' as assigned_groups,
                       stuff((select ',' + dl.line_type
                                from (select distinct t.line_type
                                        from sys_dev_task t
                                       where exists (select 1 from sys_dev_task_file tf
                                                      where tf.task_id = t.task_id and tf.file_id = a.file_id)
                                         and t.group_code = a.group_code
                                         and t.line_type is not null
                                         and (t.del_flag is null or t.del_flag = '0')) dl
                               for xml path('')), 1, 1, '') as dispatched_lines,
                       cast(null as varchar(50)) as combo_id,
                       cast(null as varchar(600)) as combo_key,
                       cast(null as nvarchar(2000)) as combo_label,
                       cast(null as int) as elem_seq,
                       case when a.group_code = 'system' and sf.project_id is not null
                            then sf.project_id
                            when a.group_code = 'industrial'
                            then a.file_id + '|' + isnull(a.version_id, '')
                            else a.file_id end as part_key,
                       cast(null as bigint) as task_id,
                       cast(null as varchar(40)) as task_no,
                       cast(0 as tinyint) as combo_has_task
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
                  left join sys_file_version ver
                         on ver.version_id = a.version_id
                        and (ver.delete_flag is null or ver.delete_flag = '0')
                 where a.assign_level = 'group'
                   and a.group_code = #{groupCode}
                   and sf.audit_status = '50'
                   and (a.close_flag is null or a.close_flag = '0')
                   and (
                         /* ① 本组对该需求没有任务 */
                         not exists (select 1 from sys_dev_task t
                                      where exists (select 1 from sys_dev_task_file tf
                                                     where tf.task_id = t.task_id and tf.file_id = a.file_id)
                                        and t.group_code = a.group_code
                                        and (t.del_flag is null or t.del_flag = '0'))
                         /*
                           ①' 本版本没建过任务即可派。
                           工业化组新旧版本并行：旧版本任务在跑时，新版本照样要能派。
                           系统组 / 数据组保持原口径：先要求任务全结单。
                         */
                         or (
                              a.group_code = 'industrial'
                              and not exists (select 1 from sys_dev_task tb2
                                               where exists (select 1 from sys_dev_task_file tf
                                                              where tf.task_id = tb2.task_id and tf.file_id = a.file_id)
                                                 and tb2.group_code = a.group_code
                                                 and (tb2.del_flag is null or tb2.del_flag = '0')
                                                 and exists (select 1 from sys_file_assign tp
                                                              where tp.file_id = a.file_id
                                                                and tp.group_code = tb2.group_code
                                                                and tp.assign_level = 'group'
                                                                and tp.assign_time &lt;= tb2.create_time
                                                                and isnull(tp.version_id, '') = isnull(a.version_id, '')))
                            )
                         or (
                              a.group_code &lt;&gt; 'industrial'
                              and not exists (select 1 from sys_dev_task ta1
                                               where exists (select 1 from sys_dev_task_file tf
                                                              where tf.task_id = ta1.task_id and tf.file_id = a.file_id)
                                                 and ta1.group_code = a.group_code
                                                 and (ta1.del_flag is null or ta1.del_flag = '0')
                                                 and ta1.task_status &lt;&gt; '40')
                              and not exists (select 1 from sys_dev_task ta2
                                               where exists (select 1 from sys_dev_task_file tf2
                                                              where tf2.task_id = ta2.task_id and tf2.file_id = a.file_id)
                                                 and ta2.group_code = a.group_code
                                                 and (ta2.del_flag is null or ta2.del_flag = '0')
                                                 and exists (select 1 from sys_file_assign tp
                                                              where tp.file_id = a.file_id
                                                                and tp.group_code = ta2.group_code
                                                                and tp.assign_level = 'group'
                                                                and tp.assign_time &lt;= ta2.create_time
                                                                and isnull(tp.version_id, '') = isnull(a.version_id, '')))
                            )
                         or (
                              exists (select 1 from sys_dev_task t2
                                       where exists (select 1 from sys_dev_task_file tf
                                                      where tf.task_id = t2.task_id and tf.file_id = a.file_id)
                                         and t2.group_code = a.group_code
                                         and t2.line_type is not null
                                         and (t2.del_flag is null or t2.del_flag = '0')
                                         and t2.task_status &lt;&gt; '40')
                              and not exists (select 1 from sys_file_dev_process p
                                               join sys_dev_task t3 on t3.task_id = p.task_id
                                               join sys_dev_task_file tf3 on tf3.task_id = t3.task_id
                                              where tf3.file_id = a.file_id
                                                and t3.group_code = a.group_code
                                                and t3.task_status &lt;&gt; '40'
                                                and (t3.del_flag is null or t3.del_flag = '0')
                                                and (a.group_code &lt;&gt; 'industrial'
                                                     or t3.source_assign_id = a.assign_id
                                                     or t3.source_assign_id is null)
                                                and (p.status is null or p.status not in ('2', '9')))
                            )
                       )
                union all
                select 'COMBO:' + c.combo_id as assign_id,
                       i.file_id,
                       '' as version_id,
                       c.group_code,
                       cast(null as varchar(20)) as line_type,
                       c.assign_by as assign_by_name,
                       c.assign_time,
                       '' as req_code,
                       '' as project_name,
                       '' as current_path,
                       cast(null as varchar(100)) as project_id,
                       cast(c.combo_label as nvarchar(1000)) as show_file_name,
                       '' as assigned_groups,
                       stuff((select ',' + dl.line_type
                                from (select distinct t2.line_type
                                        from sys_dev_task t2
                                       where t2.combo_id = c.combo_id
                                         and t2.line_type is not null
                                         and (t2.del_flag is null or t2.del_flag = '0')) dl
                               for xml path('')), 1, 1, '') as dispatched_lines,
                       c.combo_id, c.combo_key, c.combo_label, i.elem_seq,
                       'COMBO:' + c.combo_id as part_key,
                       cast(null as bigint) as task_id,
                       cast(null as varchar(40)) as task_no,
                       cast(case when exists (select 1 from sys_dev_task th
                                               where th.combo_id = c.combo_id
                                                 and th.task_status &lt;&gt; '40'
                                                 and (th.del_flag is null or th.del_flag = '0'))
                                 then 1 else 0 end as tinyint) as combo_has_task
                  from sys_req_combo c
                  join sys_req_combo_item i on i.combo_id = c.combo_id
                 where c.del_flag = '0'
                   and c.status = '1'
                   and isnull(c.close_flag, '0') = '0'
                   and c.group_code = 'industrial'
                   and c.group_code = #{groupCode}
                   and (
                         not exists (select 1 from sys_dev_task t3
                                      where t3.combo_id = c.combo_id
                                        and t3.task_status &lt;&gt; '40'
                                        and (t3.del_flag is null or t3.del_flag = '0'))
                         or (
                              exists (select 1 from sys_dev_task t4
                                       where t4.combo_id = c.combo_id
                                         and t4.task_status &lt;&gt; '40'
                                         and (t4.del_flag is null or t4.del_flag = '0'))
                              and not exists (select 1 from sys_file_dev_process p
                                               join sys_dev_task t5 on t5.task_id = p.task_id
                                              where t5.combo_id = c.combo_id
                                                and t5.task_status &lt;&gt; '40'
                                                and (t5.del_flag is null or t5.del_flag = '0')
                                                and (p.status is null or p.status not in ('2', '9')))
                            )
                         )
               union all
               select 'TASK:' + cast(t.task_id as varchar(50)) as assign_id,
                      t.source_file_id as file_id,
                      '' as version_id,
                      t.group_code,
                      t.line_type,
                      '' as assign_by_name,
                      t.create_time as assign_time,
                      sf.req_code,
                      sf.project_name,
                      sf.current_path,
                      sf.project_id,
                      cast(coalesce(fv.original_name, sf.file_name) as nvarchar(1000)) as show_file_name,
                      '' as assigned_groups,
                      t.line_type as dispatched_lines,
                      cast(null as varchar(50)) as combo_id,
                      cast(null as varchar(600)) as combo_key,
                      cast(null as nvarchar(2000)) as combo_label,
                      cast(null as int) as elem_seq,
                      t.source_file_id as part_key,
                      t.task_id,
                      t.task_no,
                      cast(0 as tinyint) as combo_has_task
                 from sys_dev_task t
                 join sys_file sf on sf.file_id = t.source_file_id
                 left join (
                     select file_id, original_name from (
                         select file_id, original_name,
                                row_number() over (partition by file_id order by create_time desc) rn
                           from sys_file_version
                          where (delete_flag is null or delete_flag = '0')
                     ) v where v.rn = 1
                 ) fv on fv.file_id = sf.file_id
                where (t.del_flag is null or t.del_flag = '0')
                  and t.group_code = #{groupCode}
                  and t.line_type = 'industrial_dev'
                  and t.task_status = '20'
                  and not exists (select 1 from sys_ind_prod_task b
                                    join sys_ind_param ip on ip.param_id = b.param_id
                                   where b.task_id = t.task_id and ip.status = '1')
                  and isnull(t.combo_id, '') = ''
                  and isnull(t.source_file_id, '') &lt;&gt; ''
                  and sf.audit_status = '50'
                  and (sf.delete_flag is null or sf.delete_flag = '0')
                  and not exists (select 1 from sys_file_assign a2
                                   where a2.file_id = t.source_file_id
                                     and a2.assign_level = 'group'
                                     and a2.group_code = t.group_code
                                     and (a2.close_flag is null or a2.close_flag = '0'))
                  and not exists (select 1 from sys_file_dev_process p
                                   where p.task_id = t.task_id
                                     and (p.status is null or p.status not in ('2', '9')))
            )
            """;

    static final String ROWS = """
            select b.assign_id, b.file_id, b.version_id, b.group_code, b.line_type,
                   b.assign_by_name, b.assign_time,
                   b.req_code, b.project_name, b.current_path, b.project_id,
                   b.show_file_name, b.assigned_groups, b.dispatched_lines,
                   b.task_id, b.task_no,
                   b.combo_id, b.combo_key, b.combo_label, b.combo_has_task,
                   pc.cnt as project_file_count,
                   case when b.combo_id is not null then pc.cnt else null end as combo_file_count,
                   fa.file_ids
              from (select base.*,
                           /* 组合行的主行取槽位最小的成员，保证主文件与 assign_id 稳定 */
                           row_number() over (partition by base.part_key
                                              order by case when base.combo_id is not null
                                                            then base.elem_seq else 0 end,
                                                       base.assign_time desc, base.assign_id desc) as rn
                      from base) b
              join (select base.part_key as pk, count(distinct base.file_id) as cnt
                      from base group by base.part_key) pc
                on pc.pk = b.part_key
              cross apply (select string_agg(d.fid, ',') within group (order by d.sq) as file_ids
                             from (select x.file_id as fid, min(coalesce(x.elem_seq, 0)) as sq
                                     from base x where x.part_key = b.part_key
                                    group by x.file_id) d) fa
             where b.rn = 1
               and (b.combo_id is null
                    or pc.cnt = (select count(1) from sys_req_combo_item ci where ci.combo_id = b.combo_id))
            """;

    /**
     * 私有构造器用于 SQL 常量类。
     */
    private PendingDispatchSql() {}
}
