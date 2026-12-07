package com.hengbao.file.mapper;

import com.hengbao.file.domain.FileRow;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询文件库目录、版本匹配和归档候选。
 * @author pigzhu
 */
@Mapper
public interface FileCatalogMapper {
    String LATEST_VERSION = """
            outer apply (select top (1) v.original_name, v.version_number, v.audit_status
                         from sys_file_version v
                         where v.file_id = sf.file_id and (v.delete_flag is null or v.delete_flag = '0')
                         order by v.create_time desc, v.version_id desc) lv
            """;

    String SERIES_COLUMNS = """
            select sf.file_id, sf.parent_id, sf.file_name, sf.current_path, sf.project_name, sf.req_code,
                   sf.audit_status, sf.file_size, sf.create_by, sf.create_time, sf.update_time,
                   lv.original_name as current_version_original_name, lv.version_number as current_version_number
            from sys_file sf
            """ + LATEST_VERSION;

    /**
     * 查询有效文件夹，供前端组装目录树。
     * @return 文件夹列表
     */
    @Select("""
            select file_id, parent_id, file_name, current_path, project_name, create_by
            from sys_file where is_folder = '1' and (delete_flag is null or delete_flag = '0')
            order by current_path, file_name
            """)
    List<FileRow> directories();

    /**
     * 查询指定需求和其最近有效版本。
     * @param fileId 文件 ID
     * @return 文件记录
     */
    @Select(SERIES_COLUMNS + " where sf.file_id = #{fileId}")
    FileRow file(@Param("fileId") String fileId);

    /**
     * 查询归档目录中可供选择的需求文件。
     * @param parentId 目标目录 ID
     * @return 需求文件列表
     */
    @Select(SERIES_COLUMNS + """
            where sf.is_folder = '0' and (sf.delete_flag is null or sf.delete_flag = '0')
              and sf.parent_id = #{parentId}
            order by sf.update_time desc, sf.file_id desc
            """)
    List<FileRow> mergeTargets(@Param("parentId") String parentId);

    /**
     * 以字面文件名前缀查询同系列需求。
     * @param prefix 版本标识之前的文件名前缀
     * @return 按提交时间倒序的同系列需求
     */
    @Select(SERIES_COLUMNS + """
            where sf.is_folder = '0' and (sf.delete_flag is null or sf.delete_flag = '0')
              and left(lv.original_name, len(#{prefix})) = #{prefix}
            order by sf.create_time desc, sf.file_id desc
            """)
    List<FileRow> series(@Param("prefix") String prefix);

    /**
     * 匹配最近更新的已归档同系列需求。
     * @param prefix 版本标识之前的文件名前缀
     * @param fileId 当前需求 ID
     * @return 同系列归档需求，无可用匹配时为 null
     */
    @Select("select top (1) * from (" + SERIES_COLUMNS + """
            where sf.is_folder = '0' and (sf.delete_flag is null or sf.delete_flag = '0')
              and sf.audit_status >= '40' and sf.file_id != #{fileId}
              and sf.current_path is not null and ltrim(rtrim(sf.current_path)) not in ('', '/')
              and left(lv.original_name, len(#{prefix})) = #{prefix}
            ) matches
            order by update_time desc, file_id desc
            """)
    FileRow archivedMatch(@Param("prefix") String prefix, @Param("fileId") String fileId);

    /**
     * 搜索可替换的归档需求和其当前版本。
     * @param keyword 可选的文件名或需求编号关键字
     * @param limit 最大返回条数
     * @return 归档需求候选
     */
    @Select("""
            <script>
            with matched as (
            select sf.file_id as fileId, sf.file_name as fileName,
                   cv.original_name as originalName, cv.version_number as versionNumber,
                   sf.req_code as reqCode, sf.project_name as projectName,
                   sf.current_path as currentPath, sf.audit_status as auditStatus,
                   row_number() over (order by sf.update_time desc, sf.create_time desc, sf.file_id desc) as rn
            from sys_file sf
            outer apply (select top (1) v.original_name, v.version_number from sys_file_version v
                         where v.file_id = sf.file_id and v.is_current = '1'
                         order by v.create_time desc, v.version_id desc) cv
            where sf.is_folder = '0' and (sf.delete_flag is null or sf.delete_flag = '0')
              and sf.audit_status &gt;= '40'
            <if test="keyword != null and keyword != ''">
                and (charindex(lower(#{keyword}), lower(isnull(cv.original_name, ''))) &gt; 0
                  or charindex(lower(#{keyword}), lower(isnull(sf.file_name, ''))) &gt; 0
                  or charindex(lower(#{keyword}), lower(isnull(sf.req_code, ''))) &gt; 0)
            </if>
            )
            select fileId, fileName, originalName, versionNumber, reqCode, projectName, currentPath, auditStatus
            from matched where rn &lt;= #{limit} order by rn
            </script>
            """)
    List<Map<String, Object>> replaceCandidates(@Param("keyword") String keyword, @Param("limit") int limit);

    /**
     * 查询需求归档时间、当前目录和已归档版本。
     * @param fileId 需求 ID
     * @return 归档信息
     */
    @Select("""
            select sf.file_id as fileId, sf.current_path as currentPath, sf.create_by as createBy,
                   su.nick_name as submitterName, convert(varchar(19), sf.create_time, 120) as createTime,
                   v.archivedVersion, v.archivedCount,
                   (select convert(varchar(19), max(c.check_time), 120)
                    from sys_file_check c where c.file_id = sf.file_id and c.after_status = '40') as archiveTime,
                   (select top (1) v.original_name from sys_file_version v where v.file_id = sf.file_id
                    order by v.create_time desc, v.version_id desc) as latestOriginalName
            from sys_file sf
            outer apply (select top (1) nick_name from sys_user
                         where user_name = sf.create_by
                         order by case when del_flag = '0' then 0 else 1 end, user_id) su
            outer apply (select max(try_cast(version_number as int)) archivedVersion, count(*) archivedCount
                         from sys_file_version where file_id = sf.file_id and audit_status = '40') v
            where sf.file_id = #{fileId}
            """)
    Map<String, Object> archiveInfo(@Param("fileId") String fileId);
}
