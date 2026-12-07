package com.hengbao.file.mapper;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hengbao.file.domain.DevProcessRow;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询历史工序附件及需求报告的派发线。
 * @author pigzhu
 */
@Mapper
public interface DevTaskReportMapper {
    /**
     * 查找返工前归档的工序。
     * @param processId 历史工序 ID
     * @return 最近归档记录
     */
    @Select("""
            select top (1) process_id, task_id, file_id, attach_path, attach_name
            from sys_file_dev_process_hist where process_id = #{processId}
            order by archived_time desc, hist_id desc
            """)
    DevProcessRow archived(@Param("processId") String processId);

    /**
     * 查询需求上的人员级和返工派发线。
     * @param fileId 需求 ID
     * @return 按派发时间排序的线
     */
    @Select("""
            select assign_id, line_type, group_code, assign_level, dev_user_name, dev_user_nick_name,
                   assign_time, upper_verify_time, upper_verify_name from sys_file_assign
            where file_id = #{fileId} and assign_level in ('staff', 'rework')
            order by assign_time, assign_id
            """)
    List<Line> lines(@Param("fileId") String fileId);

    /**
     * 识别项目中的后续软件开发任务。
     * @param taskId 当前任务 ID
     * @param projectId 项目 ID
     * @return 是否有更早的有效任务
     */
    @Select("""
            select cast(case when exists (
                select 1 from sys_dev_task a join sys_dev_task b on b.task_id = #{taskId}
                where a.project_id = #{projectId} and a.line_type = 'system' and isnull(a.del_flag, '0') = '0'
                  and (a.create_time < b.create_time or (a.create_time = b.create_time and a.task_id < b.task_id))
            ) then 1 else 0 end as bit)
            """)
    boolean upgrade(@Param("taskId") long taskId, @Param("projectId") String projectId);

    /**
     * 报告中的人员级派发信息。
     * @author pigzhu
     */
    record Line(String assignId, String lineType, String groupCode, String assignLevel, String devUserName,
                String devUserNickName,
                @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai") Date assignTime,
                @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai") Date upperVerifyTime,
                String upperVerifyName) {}
}

