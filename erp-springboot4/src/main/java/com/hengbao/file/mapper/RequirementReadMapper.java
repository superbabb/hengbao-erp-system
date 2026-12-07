package com.hengbao.file.mapper;

import com.hengbao.file.domain.FileRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 查询提交、审批和派发页面所需的需求及组合记录。
 * @author pigzhu
 */
@Mapper
public interface RequirementReadMapper {
    /**
     * 查询提交记录及其版本，支持按提交人、状态和名称筛选。
     * @param query 提交人范围、状态和名称筛选条件
     * @return 提交记录列表
     */
    @Select("<script>" + FileQueryMapper.FILE_PROJECTION + """
                <where>
                    AND sf.is_folder = '0'
                    AND (sf.delete_flag IS NULL OR sf.delete_flag = '0')
                    <if test="params.onlyMine != null and params.onlyMine != ''">
                        AND sf.create_by = #{params.onlyMine}
                    </if>
                    <if test="params.auditingScope != null">
                        AND (
                select top 1 v.audit_status
                  from sys_file_version v
                 where v.file_id = sf.file_id
                   and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc
            ) = '10'
                    </if>
                    <if test="params.statusList != null and params.statusList.size > 0">
                        AND (
                select top 1 v.audit_status
                  from sys_file_version v
                 where v.file_id = sf.file_id
                   and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc
            ) IN
                        <foreach collection="params.statusList" item="st" open="(" separator="," close=")">#{st}</foreach>
                    </if>
                    <if test="fileName != null and fileName != ''">
                        AND (sf.file_name like concat('%', #{fileName}, '%')
                             OR lv.original_name like concat('%', #{fileName}, '%'))
                    </if>
                    <if test="projectName != null and projectName != ''">
                        AND sf.project_name like concat('%', #{projectName}, '%')
                    </if>
                </where>
                order by sf.update_time desc, sf.create_time desc
            </script>
            """)
    List<FileRow> mySubmit(FileRow query);

    /**
     * 按审批页签及当前处理人筛选需求审批记录。
     * @param query 审批页签、处理人和名称筛选条件
     * @return 审批需求列表
     */
    @Select("""
            <script>
                select sf.file_id,
                       sf.parent_id,
                       sf.project_id,
                       sf.project_name,
                       sf.file_name,
                       sf.is_folder,
                       sf.file_type,
                       sf.file_size,
                       sf.current_path,
                       sf.file_path,
                       sf.remark,
                       sf.delete_flag,
                       sf.audit_status,
                       (
                select top 1 v.audit_status
                  from sys_file_version v
                 where v.file_id = sf.file_id
                   and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc
            ) as latest_version_audit_status,
                       sf.req_code,
                       sf.current_dev_id,
                       sf.create_by,
                       sf.create_time,
                       sf.update_by,
                       sf.update_time,
                       su.nick_name as create_by_nick_name,
                       (
                select top 1 v.delete_flag
                  from sys_file_version v
                 where v.file_id = sf.file_id
                 order by v.create_time desc
            ) as current_version_delete_flag,
                       lv.original_name as current_version_original_name,
                       lv.create_by as current_version_create_by,
                       lv.create_time as current_version_create_time,
                       svu.nick_name as current_version_create_by_nick_name,
                case when EXISTS (select 1 from sys_file_audit fa where fa.file_id = sf.file_id and fa.audit_status = '0') then '1' else '0' end as has_pending_audit,
                case when EXISTS (select 1 from sys_file_version pv where pv.file_id = sf.file_id and pv.audit_status = '10') then '1' else '0' end as has_pending_version,
                case when sf.is_folder = '1' then '0'
                     when sf.match_id is not null then '1'
                     when exists (select 1 from sys_file_match m
                                   where m.new_file_id = sf.file_id and m.del_flag = '0') then '1'
                     else '0' end as matched_flag
                <if test='params.auditTab == "assigned"'>
                    , (select max(a.assign_time) from sys_file_assign a
                        where a.file_id = sf.file_id and a.assign_by = #{params.currentUser}
                          and a.assign_level = 'group') as assign_time
                </if>
                from sys_file sf
                left join (
                    select user_name, nick_name from (
                        select user_name, nick_name,
                               row_number() over (partition by user_name
                                                  order by case when del_flag = '0' then 0 else 1 end,
                                                           user_id) rn
                          from sys_user
                    ) t where t.rn = 1
                ) su on sf.create_by = su.user_name
                left join (
                    select file_id, version_id, file_name, original_name, version_name,
                           version_number, file_size, audit_status, create_by, create_time
                      from (
                        select file_id, version_id, file_name, original_name, version_name,
                               version_number, file_size, audit_status, create_by, create_time,
                               row_number() over (partition by file_id order by create_time desc) rn
                          from sys_file_version
                         where (delete_flag is null or delete_flag = '0')
                    ) t where t.rn = 1
                ) lv on lv.file_id = sf.file_id
                left join (
                    select user_name, nick_name from (
                        select user_name, nick_name,
                               row_number() over (partition by user_name
                                                  order by case when del_flag = '0' then 0 else 1 end,
                                                           user_id) rn
                          from sys_user
                    ) t where t.rn = 1
                ) svu on lv.create_by = svu.user_name
                <where>
                    AND sf.is_folder = '0'
                    AND (sf.delete_flag IS NULL OR sf.delete_flag = '0')
                    <if test='params.auditTab != null and params.auditTab == "pending"'>
                        AND (
                select top 1 v.audit_status
                  from sys_file_version v
                 where v.file_id = sf.file_id
                   and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc
            ) = '10'
                    </if>
                    <if test='params.auditTab != null and params.auditTab == "checked"'>
                        AND EXISTS (SELECT 1 FROM sys_file_check c
                                    WHERE c.file_id = sf.file_id AND c.check_by = #{params.currentUser})
                    </if>
                    <if test='params.auditTab != null and params.auditTab == "assigned"'>
                        AND EXISTS (SELECT 1 FROM sys_file_assign a
                                    WHERE a.file_id = sf.file_id
                                      AND a.assign_by = #{params.currentUser}
                                      AND a.assign_level = 'group')
                    </if>
                    <if test="fileName != null and fileName != ''">
                        AND (sf.file_name like concat('%', #{fileName}, '%')
                             OR lv.original_name like concat('%', #{fileName}, '%'))
                    </if>
                    <if test="projectName != null and projectName != ''">
                        AND sf.project_name like concat('%', #{projectName}, '%')
                    </if>
                </where>
                order by sf.update_time desc
            </script>
            """)
    List<FileRow> auditCenter(FileRow query);

    /**
     * 查询已归档、未纳入有效组合且当前版本未作组级派发的需求。
     * @param query 文件名和项目名筛选条件
     * @return 可单独派发的需求列表
     */
    @Select("<script>" + FileQueryMapper.FILE_PROJECTION + """
                where sf.is_folder = '0'
                  and (sf.delete_flag is null or sf.delete_flag = '0')
                  and sf.audit_status = '40'
                  and (
                select top 1 v.audit_status
                  from sys_file_version v
                 where v.file_id = sf.file_id
                   and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc
            ) = '40'
                  and not exists (select 1 from sys_req_combo_item ci
                                    join sys_req_combo c on c.combo_id = ci.combo_id
                                   where ci.file_id = sf.file_id and c.del_flag = '0')
                  and not exists (select 1 from sys_file_assign a
                                    join sys_file_version cv
                                      on cv.file_id = sf.file_id and cv.is_current = '1'
                                   where a.file_id = sf.file_id
                                     and a.version_id = cv.version_id
                                     and a.assign_level = 'group')
                <if test="fileName != null and fileName != ''">
                  and (sf.file_name like concat('%', #{fileName}, '%')
                       or lv.original_name like concat('%', #{fileName}, '%'))
                </if>
                <if test="projectName != null and projectName != ''">
                  and sf.project_name like concat('%', #{projectName}, '%')
                </if>
                order by sf.update_time desc
            </script>
            """)
    List<FileRow> assignableFiles(FileRow query);

    /**
     * 查询待派发的有效发布组合，并汇总成员需求名称和项目。
     * @param query 可选的文件名筛选条件
     * @return 用于待派发列表的组合行
     */
    @Select("""
            <script>
            select c.combo_id as file_id,
                   cast(null as varchar(50)) as parent_id,
                   cast(null as varchar(100)) as project_id,
                   m.project_name,
                   m.file_names as file_name,
                   '0' as is_folder,
                   cast(null as varchar(50)) as file_type,
                   cast(null as bigint) as file_size,
                   cast(null as nvarchar(400)) as current_path,
                   cast(null as nvarchar(1600)) as file_path,
                   cast(null as nvarchar(2000)) as remark,
                   '0' as delete_flag,
                   '40' as audit_status,
                   '40' as latest_version_audit_status,
                   cast(c.elem_count as varchar(30)) + N' 张' as req_code,
                   cast(null as bigint) as current_dev_id,
                   c.create_by,
                   c.create_time,
                   cast(null as varchar(64)) as update_by,
                   c.create_time as update_time,
                   cu.nick_name as create_by_nick_name,
                   '0' as current_version_delete_flag,
                   m.file_names as current_version_original_name,
                   cast(null as varchar(64)) as current_version_create_by,
                   cast(null as datetime) as current_version_create_time,
                   cast(null as nvarchar(30)) as current_version_create_by_nick_name,
                   '0' as has_pending_audit,
                   '0' as has_pending_version,
                   '0' as matched_flag,
                   'combo' as row_type,
                   c.combo_id
              from sys_req_combo c
              outer apply (
                  select stuff((select '&amp;' + coalesce(sf2.file_name, ci2.file_id)
                                  from sys_req_combo_item ci2
                                  left join sys_file sf2 on sf2.file_id = ci2.file_id
                                 where ci2.combo_id = c.combo_id
                                 order by ci2.elem_seq
                                   for xml path(''), type).value('.', 'nvarchar(max)'), 1, 1, '') as file_names,
                         (select top 1 sf3.project_name
                            from sys_req_combo_item ci3
                            join sys_file sf3 on sf3.file_id = ci3.file_id
                           where ci3.combo_id = c.combo_id
                           order by ci3.elem_seq) as project_name
              ) m
              left join (
                  select user_name, nick_name from (
                      select user_name, nick_name,
                             row_number() over (partition by user_name
                                                order by case when del_flag = '0' then 0 else 1 end,
                                                         user_id) rn
                        from sys_user
                  ) t where t.rn = 1
              ) cu on cu.user_name = c.create_by
            where c.del_flag = '0'
              and c.status = '0'
            <if test="fileName != null and fileName != ''">
               and m.file_names like concat('%', #{fileName}, '%')
            </if>
            order by c.create_time desc
            </script>
            """)
    List<FileRow> assignableCombos(FileRow query);
}
