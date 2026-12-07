package com.hengbao.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hengbao.file.domain.FileVersionRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 查询和维护需求文件的历史版本及版本标签。
 * @author pigzhu
 */
@Mapper
public interface FileVersionMapper extends BaseMapper<FileVersionRow> {
    /**
     * 查询文件全部版本及其申请作废状态。
     * @param fileId 文件 ID
     * @return 按版本和时间倒序的历史记录
     */
    @Select("""
            select v.*, u.nick_name as create_by_nick_name,
                   case when exists (select 1 from sys_file_audit a
                        where a.version_id = v.version_id and a.audit_status = '0')
                        then '1' else '0' end as has_pending_audit
            from sys_file_version v
            outer apply (select top (1) nick_name from sys_user where user_name = v.create_by
                         order by case when del_flag = '0' then 0 else 1 end, user_id) u
            where v.file_id = #{fileId}
            order by v.version_number desc, v.create_time desc
            """)
    List<FileVersionRow> versions(@Param("fileId") String fileId);

    /**
     * 查询当前生效版本。
     * @param fileId 文件 ID
     * @return 当前版本，缺失时为 null
     */
    @Select("""
            select top (1) * from sys_file_version where file_id = #{fileId} and is_current = '1'
            order by create_time desc, version_id desc
            """)
    FileVersionRow current(@Param("fileId") String fileId);

    /**
     * 查找指定状态的有效版本。
     * @param fileId 文件 ID
     * @param status 审核状态
     * @return 按提交时间倒序排列的版本
     */
    @Select("""
            select * from sys_file_version where file_id = #{fileId} and audit_status = #{status}
              and (delete_flag is null or delete_flag = '0')
            order by create_time desc, version_id desc
            """)
    List<FileVersionRow> byStatus(@Param("fileId") String fileId, @Param("status") String status);

    /**
     * 设置文件的唯一当前版本。
     * @param fileId 文件 ID
     * @param versionId 当前版本 ID
     */
    @Update("""
            update sys_file_version set is_current = case when version_id = #{versionId} then '1' else '0' end
            where file_id = #{fileId}
            """)
    void setCurrent(@Param("fileId") String fileId, @Param("versionId") String versionId);

    /**
     * 为锁定文件计算下一个版本序号。
     * @param fileId 文件 ID
     * @return 新版本序号
     */
    @Select("""
            select coalesce(max(try_cast(version_number as int)), count(*)) + 1
            from sys_file_version where file_id = #{fileId}
            """)
    int nextNumber(@Param("fileId") String fileId);

    /**
     * 检查目标需求下是否已有同名版本。
     * @param fileId 目标需求 ID
     * @param originalName 版本展示名
     * @return 相同展示名的版本数
     */
    @Select("""
            select count(*) from sys_file_version where file_id = #{fileId}
              and lower(original_name) = lower(#{originalName})
            """)
    int duplicateName(@Param("fileId") String fileId, @Param("originalName") String originalName);

    /**
     * 增加版本成功下载次数。
     * @param versionId 下载的版本 ID
     */
    @Update("update sys_file_version set download_count = coalesce(download_count, 0) + 1 where version_id = #{versionId}")
    void downloaded(@Param("versionId") String versionId);

    /**
     * 查询文件级及版本级标签。
     * @param fileId 文件 ID
     * @return 标签及其关联的版本 ID
     */
    @Select("select version_id, dict_value from file_dict where file_id = #{fileId}")
    List<VersionTag> tags(@Param("fileId") String fileId);

    /**
     * 文件或版本关联的字典标签。
     * @author pigzhu
     */
    record VersionTag(String versionId, String dictValue) {}
}
