package com.hengbao.file.mapper;

import com.hengbao.file.domain.FileLogRow;
import com.hengbao.file.domain.FileLogStats;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询文件操作日志的列表、详情和汇总统计。
 * @author pigzhu
 */
@Mapper
public interface FileLogReadMapper {
    /**
     * 按文件、版本、操作人和时间等条件查询文件日志。
     * @param query 文件日志筛选条件
     * @return 默认按操作时间倒序排列的日志列表
     */
    @Select("""
            <script>
            select fol.oper_id,
                   fol.file_id,
                   fol.version_id,
                   fol.project_name,
                   fol.business_type,
                   sdd.dict_label as business_type_name,
                   fol.file_name,
                   fol.version_number,
                   fol.file_size,
                   fol.oper_type,
                   fol.oper_user_id,
                   fol.oper_user_name,
                   su.nick_name as oper_user_nick_name,
                   fol.oper_ip,
                   fol.oper_time,
                   fol.before_status,
                   fol.after_status,
                   fol.remark,
                   fol.create_by,
                   fol.create_time,
                   fol.update_by,
                   fol.update_time
                        from sys_file_oper_log fol
                       left join sys_user su on fol.oper_user_id = su.user_id
                       left join sys_dict_data sdd on fol.business_type = sdd.dict_value and sdd.dict_type='sys_business_type'
            <where>
                <if test="fileId != null  and fileId != ''"> and file_id = #{fileId}</if>
                <if test="versionId != null  and versionId != ''"> and version_id = #{versionId}</if>
                <if test="projectName != null  and projectName != ''"> and project_name like concat('%', #{projectName}, '%')</if>
                <if test="businessType != null  and businessType != ''"> and business_type = #{businessType}</if>
                <if test="fileName != null  and fileName != ''"> and file_name like concat('%', #{fileName}, '%')</if>
                <if test="operType != null  and operType != ''"> and oper_type = #{operType}</if>
                <if test="operUserId != null "> and oper_user_id = #{operUserId}</if>
                <if test="operUserName != null  and operUserName != ''"> and oper_user_name like concat('%', #{operUserName}, '%')</if>
                <if test="operIp != null  and operIp != ''"> and oper_ip = #{operIp}</if>
                <if test="params.beginTime != null and params.beginTime != ''"> and CONVERT(date, oper_time) &gt;= #{params.beginTime}</if>
                <if test="params.endTime != null and params.endTime != ''"> and CONVERT(date, oper_time) &lt;= #{params.endTime}</if>
            </where>
            order by oper_time desc
            </script>
            """)
    List<FileLogRow> list(FileLogRow query);

    /**
     * 按操作 ID 查询文件日志及操作人、业务类型的展示信息。
     * @param operId 操作日志 ID
     * @return 日志记录，不存在时为 null
     */
    @Select("""
            <script>
            select fol.oper_id,
                   fol.file_id,
                   fol.version_id,
                   fol.project_name,
                   fol.business_type,
                   sdd.dict_label as business_type_name,
                   fol.file_name,
                   fol.version_number,
                   fol.file_size,
                   fol.oper_type,
                   fol.oper_user_id,
                   fol.oper_user_name,
                   su.nick_name as oper_user_nick_name,
                   fol.oper_ip,
                   fol.oper_time,
                   fol.before_status,
                   fol.after_status,
                   fol.remark,
                   fol.create_by,
                   fol.create_time,
                   fol.update_by,
                   fol.update_time
                        from sys_file_oper_log fol
                       left join sys_user su on fol.oper_user_id = su.user_id
                       left join sys_dict_data sdd on fol.business_type = sdd.dict_value and sdd.dict_type='sys_business_type'
            where oper_id = #{operId}
            </script>
            """)
    FileLogRow detail(@Param("operId") Long operId);

    /**
     * 按文件、项目、业务类型、操作人和日期统计文件日志。
     * @param query 文件日志统计条件
     * @return 上传次数、下载次数和操作总数
     */
    @Select("""
            <script>
            select
                sum(case when oper_type = 'upload' then 1 else 0 end) as uploadCount,
                sum(case when oper_type = 'download' then 1 else 0 end) as downloadCount,
                count(*) as total
            from sys_file_oper_log
            <where>
                <if test="fileId != null  and fileId != ''"> and file_id = #{fileId}</if>
                <if test="operUserId != null "> and oper_user_id = #{operUserId}</if>
                <if test="operUserName != null  and operUserName != ''"> and oper_user_name like concat('%', #{operUserName}, '%')</if>
                <if test="params.beginTime != null and params.beginTime != ''"> and CONVERT(date, oper_time) &gt;= #{params.beginTime}</if>
                <if test="params.endTime != null and params.endTime != ''"> and CONVERT(date, oper_time) &lt;= #{params.endTime}</if>
                <if test="businessType != null  and businessType != ''"> and business_type = #{businessType}</if>
                <if test="projectName != null  and projectName != ''"> and project_name like concat('%', #{projectName}, '%')</if>
                <if test="fileName != null  and fileName != ''"> and file_name like concat('%', #{fileName}, '%')</if>
            </where>
            </script>
            """)
    FileLogStats stats(FileLogRow query);
}
