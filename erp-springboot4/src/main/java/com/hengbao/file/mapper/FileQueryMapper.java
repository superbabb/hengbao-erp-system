package com.hengbao.file.mapper;

import com.hengbao.file.domain.FileRow;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

/**
 * 查询文件库目录、后代节点和需求标签，并将目录路径解析为文件 ID。
 * @author pigzhu
 */
@Mapper
public interface FileQueryMapper {
    String FILE_PROJECTION = """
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
        """;

    /**
     * 按目录范围及筛选条件查询文件和文件夹。
     * @param query 目录范围、递归选项及文件筛选条件
     * @return 文件夹优先、同类按创建时间倒序排列的目录行
     */
    @Select("<script>" + FILE_PROJECTION + """
        <where>
            <choose>
                <when test="params.recursive">
                    <choose>
                        <when test='params.parentPath != null and params.parentPath != "" and params.parentPath != "/"'>
                            AND (
                                sf.current_path = #{params.parentPath}
                                OR sf.current_path = CONCAT(#{params.parentPath}, '/')
                                OR sf.current_path LIKE CONCAT(#{params.parentPath}, '/%')
                            )
                            <if test="parentId != null and parentId != '' and parentId != 'root'">
                                AND sf.file_id != #{parentId}
                            </if>
                        </when>
                        <otherwise>
                            AND sf.current_path IS NOT NULL AND sf.current_path != '' AND sf.current_path != '/'
                        </otherwise>
                    </choose>
                </when>
                <otherwise>
                    <if test="parentId != null and parentId != ''">
                        <choose>
                            <when test="parentId eq 'root'">
                                AND (sf.parent_id = 'root' OR sf.parent_id IS NULL OR sf.parent_id = '')
                            </when>
                            <otherwise>
                                AND sf.parent_id = #{parentId}
                            </otherwise>
                        </choose>
                    </if>
                </otherwise>
            </choose>
            <if test='params.hideInvalid != null and params.hideInvalid == "1"'>
                AND (sf.delete_flag IS NULL OR sf.delete_flag = '0')
            </if>
            <if test="tags != null and tags.size > 0">
                AND EXISTS (SELECT 1 FROM file_dict fd WHERE fd.file_id = sf.file_id AND fd.dict_value IN
                <foreach collection="tags" item="tag" open="(" separator="," close=")">#{tag}</foreach>)
            </if>
            <if test="projectId != null and projectId != ''">
                AND sf.project_id = #{projectId}
            </if>
            <if test="projectName != null and projectName != ''">
                AND sf.project_name like concat('%', #{projectName}, '%')
            </if>
            <if test="fileName != null and fileName != ''">
                AND (sf.file_name like concat('%', #{fileName}, '%')
                     OR lv.original_name like concat('%', #{fileName}, '%'))
            </if>
            <if test="isFolder != null and isFolder != ''">
                AND sf.is_folder =  #{isFolder}
            </if>
            <if test="currentPath != null and currentPath != ''">
                AND sf.current_path =  #{currentPath}
            </if>
            <if test="params.beginTime != null and params.beginTime != ''">
                AND CONVERT(varchar(10), sf.create_time, 112) >= REPLACE(#{params.beginTime}, '-', '')
            </if>
            <if test="params.endTime != null and params.endTime != ''">
                AND CONVERT(varchar(10), sf.create_time, 112) &lt;= REPLACE(#{params.endTime}, '-', '')
            </if>
            <if test="createBy != null and createBy != ''">
                AND sf.create_by = #{createBy}
            </if>
            <if test="params.minAuditStatus != null and params.minAuditStatus != ''">
                AND (sf.is_folder = '1' OR sf.audit_status &gt;= #{params.minAuditStatus})
            </if>
        </where>
        order by sf.is_folder desc, sf.create_time desc
        """ + "</script>")
    List<FileRow> selectDirectory(FileRow query);

    /**
     * 查询指定路径下的候选后代节点供目录内搜索。
     * @param query 包含父目录路径的查询对象
     * @return 按当前路径排序的文件和目录节点
     */
    @Select("<script>" + FILE_PROJECTION + """
        <where>
            <choose>
                <when test='params.parentPath != null and params.parentPath != "" and params.parentPath != "/"'>
                    AND (
                        sf.current_path LIKE CONCAT(#{params.parentPath}, '/%')
                        OR sf.current_path = #{params.parentPath}
                    )
                </when>
                <otherwise>
                    AND sf.current_path IS NOT NULL AND sf.current_path != '' AND sf.current_path != '/'
                </otherwise>
            </choose>
        </where>
        order by sf.current_path asc
        """ + "</script>")
    List<FileRow> selectDescendants(FileRow query);

    /**
     * 按完整目录路径查找最近创建的目录记录。
     * @param path 目录的完整路径
     * @return 目录文件 ID，无匹配时为 null
     */
    @Select("""
            select top 1 file_id from sys_file
            where is_folder = '1' and current_path = #{path}
            order by create_time desc
            """)
    String resolveDirectory(@Param("path") String path);

    /**
     * 批量查询有效需求标签，优先取当前版本标签，无版本标签时回退到文件标签。
     * @param fileIds 非空文件 ID 列表
     * @return 文件 ID 和标签字典值的映射列表
     */
    @Select("<script>" + """
        select fd.file_id as fileId, fd.dict_value as dictValue
        from file_dict fd
        outer apply (
            select top 1 v.version_id
            from sys_file_version v
            where v.file_id = fd.file_id and v.is_current = '1'
        ) cv
        where fd.file_id in
        <foreach collection="fileIds" item="fileId" open="(" separator="," close=")">#{fileId}</foreach>
          and (
            fd.version_id = cv.version_id
            or (
              fd.version_id is null
              and not exists (
                  select 1 from file_dict vd
                  where vd.file_id = fd.file_id and vd.version_id = cv.version_id
              )
            )
          )
        """ + "</script>")
    List<FileTag> selectTags(@Param("fileIds") List<String> fileIds);

    /**
     * 承载文件 ID 与标签字典值的查询映射。
     * @author pigzhu
     */
    @Data
    class FileTag {
        private String fileId;
        private String dictValue;
    }
}
