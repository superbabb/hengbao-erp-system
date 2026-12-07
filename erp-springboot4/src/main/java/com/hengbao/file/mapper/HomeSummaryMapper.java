package com.hengbao.file.mapper;

import com.hengbao.file.domain.FileRow;
import java.util.Map;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 为首页提供提交、审批、开发、派发和数据接收等业务统计。
 * @author pigzhu
 */
@Mapper
public interface HomeSummaryMapper {
    /**
     * 按提交者统计最新版本的审批、驳回和归档状态。
     * @param filter 包含提交人账号的查询对象
     * @return 审批中、已驳回和已归档的计数
     */
    @Select("""
            <script>
            select
                isnull(sum(case when lv.audit_status = '10' then 1 else 0 end), 0) as auditing,
                isnull(sum(case when lv.audit_status = '20' then 1 else 0 end), 0) as rejected,
                isnull(sum(case when lv.audit_status in ('30','40','50') then 1 else 0 end), 0) as archived
            from sys_file sf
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
            where sf.is_folder = '0'
              and (sf.delete_flag is null or sf.delete_flag = '0')
              and sf.create_by = #{params.onlyMine}
            </script>
            """)
    Map<String, Object> submitter(FileRow filter);

    /**
     * 汇总待审核、待派发和待作废审核事项。
     * @return 审核、派发及作废审核计数
     */
    @Select("""
            <script>
            select
                isnull(sum(case when lv.audit_status = '10' then 1 else 0 end), 0) as pending,
                /* 普通表：与 selectAssignableFiles 逐字一致。用标量子查询而非 SUM(CASE)，
                   SQL Server 不允许聚合参数里再嵌子查询 */
                isnull((select count(1) from sys_file f2
                         where f2.is_folder = '0'
                           and (f2.delete_flag is null or f2.delete_flag = '0')
                           and f2.audit_status = '40'
                           and (select top 1 v.audit_status from sys_file_version v
                                 where v.file_id = f2.file_id
                                   and (v.delete_flag is null or v.delete_flag = '0')
                                 order by v.create_time desc) = '40'
                           and not exists (select 1 from sys_req_combo_item ci
                                             join sys_req_combo c on c.combo_id = ci.combo_id
                                            where ci.file_id = f2.file_id
                                              and c.del_flag = '0')
                           and not exists (select 1 from sys_file_assign a
                                             join sys_file_version cv
                                               on cv.file_id = f2.file_id and cv.is_current = '1'
                                            where a.file_id = f2.file_id
                                              and a.version_id = cv.version_id
                                              and a.assign_level = 'group')), 0)
                /* 组合行：与 selectAssignableCombos 逐字一致 */
                + isnull((select count(1) from sys_req_combo c2
                           where c2.del_flag = '0' and c2.status = '0'), 0) as toAssign,
                /* 作废审核：与审核中心「作废审核」页签同源（sys_file_audit 待处理） */
                isnull((select count(*) from sys_file_audit a where a.audit_status = '0'), 0) as toInvalid
            from sys_file sf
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
            where sf.is_folder = '0'
              and (sf.delete_flag is null or sf.delete_flag = '0')
            </script>
            """)
    Map<String, Object> auditor();

    /**
     * 按开发人员、工序状态和任务状态统计任务。
     * @param userId 开发人员 ID
     * @param processStatus 可选的工序状态
     * @param statusIn 可选的逗号分隔任务状态
     * @return 匹配的任务数
     */
    @Select("""
            <script>
            select count(1)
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
            </script>
            """)
    long developerTasks(@Param("userId") Long userId, @Param("processStatus") String processStatus, @Param("statusIn") String statusIn);

    /**
     * 统计指定组待派发的需求、发布组合和相关任务。
     * @param groupCode 派发组编码
     * @return 待派发事项数
     */
    @Select("""
            <script>
            """ + PendingDispatchSql.BASE + ", pending_cnt as (" + PendingDispatchSql.ROWS + """
            )
            select count(1) from pending_cnt
            </script>
            """)
    long pendingDispatch(@Param("groupCode") String groupCode);

    /**
     * 统计指定组处于待上级验证状态的任务。
     * @param groupCode 派发组编码
     * @return 满足任务及工序状态条件的任务数
     */
    @Select("""
            <script>
            select count(1)
              from sys_dev_task t
             where t.task_status in ('20', '30')
               and (t.del_flag is null or t.del_flag = '0')
               and t.group_code = #{groupCode}
               and exists (select 1 from sys_file_dev_process p
                            where p.task_id = t.task_id and p.status = '1')
            </script>
            """)
    long upperVerify(@Param("groupCode") String groupCode);

    /**
     * 统计指定工序线待接收的工序。
     * @param lineType 工序线编码
     * @return 排除状态 2 和 9 后的工序数
     */
    @Select("""
            <script>
            select count(1) from sys_file_dev_process
            where line_type = #{lineType}
              and status not in ('2', '9')
            </script>
            """)
    long unreceived(@Param("lineType") String lineType);

    /**
     * 统计指定工序线已接收的工序。
     * @param lineType 工序线编码
     * @return 状态为已接收的工序数
     */
    @Select("""
            <script>
            select count(1) from sys_file_dev_process
            where line_type = #{lineType}
              and status = '2'
            </script>
            """)
    long received(@Param("lineType") String lineType);
}
