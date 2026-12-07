package com.hengbao.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hengbao.file.domain.FileRow;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 更新文件库主表、目录归属及文件标签。
 * @author pigzhu
 */
@Mapper
public interface FileEntryMapper extends BaseMapper<FileRow> {
    /**
     * 在事务中锁定并读取文件库主表行。
     * @param fileId 文件或目录 ID
     * @return 文件记录
     */
    @Select("select * from sys_file with (updlock, rowlock) where file_id = #{fileId}")
    FileRow lock(@Param("fileId") String fileId);

    /**
     * 查询当前逻辑目录路径指向的有效文件夹。
     * @param path 以斜杠开头和结尾的目录路径
     * @return 文件夹记录
     */
    @Select("""
            select top (1) * from sys_file
            where current_path = #{path} and is_folder = '1' and (delete_flag is null or delete_flag = '0')
            order by create_time desc, file_id desc
            """)
    FileRow directory(@Param("path") String path);

    /**
     * 在事务中检查目标目录的同名对象。
     * @param parentId 目录 ID
     * @param name 文件或目录名称
     * @param exceptId 需要排除的对象 ID
     * @return 同名对象数
     */
    @Select("""
            select count(*) from sys_file with (updlock, holdlock)
            where file_name = #{name}
              and (parent_id = #{parentId} or (#{parentId} = 'root' and (parent_id is null or parent_id = '')))
              and (#{exceptId,jdbcType=VARCHAR} is null or file_id != #{exceptId,jdbcType=VARCHAR})
            """)
    int countName(@Param("parentId") String parentId, @Param("name") String name, @Param("exceptId") String exceptId);

    /**
     * 查询文件夹的直接子项。
     * @param parentId 父目录 ID
     * @return 子文件与目录
     */
    @Select("select * from sys_file where parent_id = #{parentId} order by file_id")
    List<FileRow> children(@Param("parentId") String parentId);

    /**
     * 用新路径前缀更新目录中的所有后代。
     * @param before 移动前的路径前缀
     * @param after 移动后的路径前缀
     * @param folderId 移动中的文件夹 ID
     */
    @Update("""
            update sys_file set current_path = concat(#{after}, substring(current_path, len(#{before}) + 1, 4000)),
                   file_path = case when is_folder = '1'
                     then concat(#{after}, substring(current_path, len(#{before}) + 1, 4000)) else file_path end
            where left(current_path, len(#{before})) = #{before} and file_id != #{folderId}
            """)
    void moveDescendants(@Param("before") String before, @Param("after") String after,
                         @Param("folderId") String folderId);

    /**
     * 查询当天已分配的最大需求流水号并锁定查询范围。
     * @param prefix 需求编号的日期前缀
     * @return 最大流水号，尚无记录时为零
     */
    @Select("""
            select coalesce(max(try_cast(substring(req_code, len(#{prefix}) + 1, 20) as int)), 0)
            from sys_file with (updlock, holdlock) where req_code like concat(#{prefix}, '%')
            """)
    int maxRequestSequence(@Param("prefix") String prefix);

    /**
     * 清理文件级或指定版本的标签。
     * @param fileId 文件 ID
     * @param versionId 可选的版本 ID
     */
    @Delete("""
            delete from file_dict where file_id = #{fileId}
              and (version_id = #{versionId,jdbcType=VARCHAR}
                or (#{versionId,jdbcType=VARCHAR} is null and version_id is null))
            """)
    void clearTags(@Param("fileId") String fileId, @Param("versionId") String versionId);

    /**
     * 写入一条文件标签关联。
     * @param tagId 新关联 ID
     * @param fileId 文件 ID
     * @param versionId 可选的版本 ID
     * @param value 标签字典值
     * @param actor 操作人账号
     */
    @Insert("""
            insert into file_dict (file_tag_id, file_id, version_id, dict_value, create_by, create_time)
            values (#{tagId}, #{fileId}, #{versionId,jdbcType=VARCHAR}, #{value}, #{actor}, getdate())
            """)
    void addTag(@Param("tagId") String tagId, @Param("fileId") String fileId, @Param("versionId") String versionId,
                @Param("value") String value, @Param("actor") String actor);

    /**
     * 将版本标签关联迁移到并入目标。
     * @param versionId 并入的版本 ID
     * @param fileId 目标文件 ID
     */
    @Update("update file_dict set file_id = #{fileId} where version_id = #{versionId}")
    void rebindVersionTags(@Param("versionId") String versionId, @Param("fileId") String fileId);

    /**
     * 删除已移除文件的全部标签。
     * @param fileId 文件或目录 ID
     */
    @Delete("delete from file_dict where file_id = #{fileId}")
    void deleteTags(@Param("fileId") String fileId);

    /**
     * 检查仍有未驳回的文件或版本引用附件。
     * @param path 附件物理路径
     * @return 对同一物理路径的有效引用数
     */
    @Select("""
            select (select count(*) from sys_file where file_path = #{path}
                    and coalesce(delete_flag, '0') = '0' and coalesce(audit_status, '') != '20'
                    and coalesce(is_folder, '0') = '0')
                 + (select count(*) from sys_file_version where file_path = #{path}
                    and coalesce(audit_status, '') != '20')
            """)
    int pathReferences(@Param("path") String path);

    /**
     * 将需求的已知派发版本关联更新为替换后的版本。
     * @param fileId 需求表 ID
     * @param versionId 替换版本 ID
     * @return 更新的派发记录数
     */
    @Update("""
            update a set version_id = #{versionId} from sys_file_assign a where a.file_id = #{fileId}
              and (a.version_id is null or exists (
                  select 1 from sys_file_version v where v.version_id = a.version_id
                    and v.file_id = #{fileId} and v.version_id != #{versionId}
              ))
            """)
    int rebindAssignments(@Param("fileId") String fileId, @Param("versionId") String versionId);

    /**
     * 标记一个归档时识别的全新 Excel 需求。
     * @param id 匹配记录 ID
     * @param fileId 新需求 ID
     * @param folderId 所属目录 ID
     * @param actor 操作人账号
     */
    @Insert("""
            insert into sys_file_match (match_id, new_file_id, match_type, folder_id, del_flag, create_by, create_time)
            select #{id}, #{fileId}, '3', #{folderId}, '0', #{actor}, getdate()
            where not exists (select 1 from sys_file_match where del_flag = '0'
                              and (new_file_id = #{fileId} or old_file_id = #{fileId}))
            """)
    void markNew(@Param("id") String id, @Param("fileId") String fileId,
                 @Param("folderId") String folderId, @Param("actor") String actor);
}
