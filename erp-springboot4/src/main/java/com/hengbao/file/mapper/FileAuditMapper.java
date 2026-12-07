package com.hengbao.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hengbao.file.domain.FileAuditRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 查询并维护文件作废申请。
 * @author pigzhu
 */
@Mapper
public interface FileAuditMapper extends BaseMapper<FileAuditRow> {
    String FILE_NAME = """
            coalesce(nullif(a.file_name, ''), (
                 select top (1) nullif(v.original_name, '') from sys_file_version v
                 where v.file_id = a.file_id and (v.delete_flag is null or v.delete_flag = '0')
                 order by v.create_time desc, v.version_id desc
            ), (select nullif(f.file_name, '') from sys_file f where f.file_id = a.file_id))
            """;
    String COLUMNS = """
            a.audit_id, a.file_id, a.version_id, a.project_name, a.version_number,
            a.apply_user_id, a.apply_user_name, a.apply_user_nick_name,
            a.audit_user_id, a.audit_user_name, a.audit_user_nick_name, a.audit_status,
            a.apply_reason, a.audit_remark, a.create_by, a.create_time, a.update_by, a.update_time,
            """ + FILE_NAME + " as file_name ";

    /**
     * 根据作废对象、人员、状态和日期查询申请。
     * @param filter 作废申请筛选条件
     * @return 符合筛选条件的作废申请
     */
    @Select("<script> select " + COLUMNS + """
            from sys_file_audit a
            <where>
                <if test="fileId != null and fileId != ''">and a.file_id = #{fileId}</if>
                <if test="fileName != null and fileName != ''">
                    and
            """ + FILE_NAME + """
                    like concat('%', #{fileName}, '%')
                </if>
                <if test="applyUserId != null and applyUserId != 0">and a.apply_user_id = #{applyUserId}</if>
                <if test="auditUserId != null and auditUserId != 0">and a.audit_user_id = #{auditUserId}</if>
                <if test="auditStatus != null and auditStatus != ''">and a.audit_status = #{auditStatus}</if>
                <if test="params.beginTime != null and params.beginTime != ''">
                    and convert(varchar(8), a.create_time, 112) &gt;= replace(#{params.beginTime}, '-', '')
                </if>
                <if test="params.endTime != null and params.endTime != ''">
                    and convert(varchar(8), a.create_time, 112) &lt;= replace(#{params.endTime}, '-', '')
                </if>
            </where>
            order by a.create_time desc, a.audit_id desc
            </script>
            """)
    List<FileAuditRow> list(FileAuditRow filter);

    /**
     * 查询指定作废申请及可用的文件名。
     * @param auditId 作废申请 ID
     * @return 申请详情
     */
    @Select("select " + COLUMNS + " from sys_file_audit a where a.audit_id = #{auditId}")
    FileAuditRow detail(@Param("auditId") String auditId);

    /**
     * 查询指定文件最近一条作废申请。
     * @param fileId 文件 ID
     * @return 最近的作废申请记录
     */
    @Select("select top (1) " + COLUMNS + """
            from sys_file_audit a where a.file_id = #{fileId}
            order by a.create_time desc, a.audit_id desc
            """)
    FileAuditRow latest(@Param("fileId") String fileId);

    /**
     * 锁定作废申请，防止并发审核重复推进。
     * @param auditId 作废申请 ID
     * @return 锁定的申请
     */
    @Select("select * from sys_file_audit with (updlock, rowlock) where audit_id = #{auditId}")
    FileAuditRow lock(@Param("auditId") String auditId);

    /**
     * 查询同一文件或版本有无未处理的作废申请。
     * @param fileId 文件 ID
     * @param versionId 可选的版本 ID
     * @return 申请数
     */
    @Select("""
            select count(*) from sys_file_audit where file_id = #{fileId} and audit_status = '0'
              and (version_id = #{versionId,jdbcType=VARCHAR} or
                   (#{versionId,jdbcType=VARCHAR} is null and nullif(version_id, '') is null))
            """)
    int pending(@Param("fileId") String fileId, @Param("versionId") String versionId);

    /**
     * 锁定待修改的文件行。
     * @param fileId 文件 ID
     * @return 文件 ID，不存在时为 null
     */
    @Select("select file_id from sys_file with (updlock, rowlock) where file_id = #{fileId}")
    String lockFile(@Param("fileId") String fileId);

    /**
     * 将文件标记为作废。
     * @param fileId 文件 ID
     * @return 更新行数
     */
    @Update("update sys_file set delete_flag = '1', update_time = getdate() where file_id = #{fileId}")
    int invalidateFile(@Param("fileId") String fileId);
}
