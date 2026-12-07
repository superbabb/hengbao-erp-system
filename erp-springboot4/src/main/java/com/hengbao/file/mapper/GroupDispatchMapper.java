package com.hengbao.file.mapper;

import com.hengbao.file.domain.DispatchLine;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 维护需求和发布组合的组级派发。
 * @author pigzhu
 */
@Mapper
public interface GroupDispatchMapper {
    /**
     * 检查指定版本是否已经派到该组。
     * @param fileId 需求 ID
     * @param group 目标组编码
     * @param versionId 版本 ID，可为空
     * @param allVersions 是否检查该组的所有历史派发
     * @return 派发次数，包含已关闭记录
     */
    @Select("""
            select count(*) from sys_file_assign
            where file_id = #{fileId} and group_code = #{group} and assign_level = 'group'
              and (#{allVersions} = 1 or version_id = #{versionId,jdbcType=VARCHAR}
                   or (version_id is null and #{versionId,jdbcType=VARCHAR} is null))
            """)
    int assigned(@Param("fileId") String fileId, @Param("group") String group,
                 @Param("versionId") String versionId, @Param("allVersions") boolean allVersions);

    /**
     * 统计文件参加的有效发布组合。
     * @param fileId 需求 ID
     * @return 组合数
     */
    @Select("""
            select count(*) from sys_req_combo_item i join sys_req_combo c on c.combo_id = i.combo_id
            where i.file_id = #{fileId} and c.del_flag = '0'
            """)
    int combos(@Param("fileId") String fileId);

    /**
     * 新增组派发或自助数据组的接收线。
     * @param row 派发信息
     */
    @Insert("""
            insert into sys_file_assign (assign_id, file_id, group_code, version_id, assign_level, parent_assign_id,
                                         line_type, assign_by, assign_by_name, assign_time, assign_remark, create_by, create_time)
            values (#{id}, #{fileId}, #{group}, #{versionId,jdbcType=VARCHAR}, #{level}, #{parent,jdbcType=VARCHAR},
                    #{line,jdbcType=VARCHAR}, #{actor}, #{actorName}, getdate(), #{remark,jdbcType=NVARCHAR}, #{actor}, getdate())
            """)
    void insert(Assignment row);

    /**
     * 为数据组建立可认领的接收工序。
     * @param processId 工序 ID
     * @param fileId 需求 ID
     * @param assignId 数据接收派发线 ID
     * @param actor 创建人账号
     */
    @Insert("""
            insert into sys_file_dev_process (process_id, file_id, assign_id, line_type, process_code, process_name,
                                              seq_no, need_attach, status, create_by, create_time)
            values (#{processId}, #{fileId}, #{assignId}, 'data', 'data_deploy', N'更新生产配置',
                    1, '0', '0', #{actor}, getdate())
            """)
    void openDataProcess(@Param("processId") String processId, @Param("fileId") String fileId,
                         @Param("assignId") String assignId, @Param("actor") String actor);

    /**
     * 收口已派系统线中属于同一需求的旧版工序。
     * @param fileId 升版需求 ID
     */
    @Update("""
            update p set status = case when p.status = '1' then '2' else '9' end,
                   verify_by = case when p.status = '1' then 'system' else p.verify_by end,
                   verify_name = case when p.status = '1' then N'版本升级自动通过' else p.verify_name end,
                   verify_time = case when p.status = '1' then getdate() else p.verify_time end,
                   verify_remark = case when p.status = '1' then N'需求表已升版，原待验收工序自动通过' else p.verify_remark end,
                   dev_remark = case when p.status = '0' then N'【不适用】版本升级自动作废：新版本已派发' else p.dev_remark end
            from sys_file_dev_process p join sys_dev_task t on t.task_id = p.task_id
            where p.file_id = #{fileId} and p.line_type = 'system' and p.status in ('0', '1')
              and t.task_status != '40' and (t.del_flag is null or t.del_flag = '0')
            """)
    void closeOldSystemProcesses(@Param("fileId") String fileId);

    /**
     * 清理原有的需求条目。
     * @param fileId 需求 ID
     */
    @Delete("delete from file_requirement_item where file_id = #{fileId}")
    void clearRequirements(@Param("fileId") String fileId);

    /**
     * 保存系统线派发的需求条目。
     * @param id 条目 ID
     * @param fileId 需求 ID
     * @param index 条目顺序
     * @param content 需求内容
     * @param actor 操作人账号
     */
    @Insert("""
            insert into file_requirement_item (requirement_id, file_id, seq_no, content, create_by, create_time)
            values (#{id}, #{fileId}, #{index}, #{content}, #{actor}, getdate())
            """)
    void requirement(@Param("id") String id, @Param("fileId") String fileId, @Param("index") int index,
                     @Param("content") String content, @Param("actor") String actor);

    /**
     * 查询有效组派发记录的运行业务字段。
     * @param assignId 派发 ID
     * @return 组派发记录
     */
    @Select("select assign_id, file_id, group_code, close_flag from sys_file_assign where assign_id = #{assignId} and assign_level = 'group'")
    DispatchLine group(@Param("assignId") String assignId);

    /**
     * 查询项目中的有效需求 ID。
     * @param projectId 项目 ID
     * @return 项目需求列表
     */
    @Select("""
            select file_id from sys_file where project_id = #{projectId}
              and (delete_flag is null or delete_flag = '0') and (is_folder is null or is_folder = '0')
            order by file_id
            """)
    List<String> projectFiles(@Param("projectId") String projectId);

    /**
     * 检查需求在目标组中是否已有开发任务。
     * @param fileId 需求 ID
     * @param group 组编码
     * @param onlyOpen 是否仅统计未结单任务
     * @return 已建任务数
     */
    @Select("""
            select count(*) from sys_dev_task t
            where t.group_code = #{group} and coalesce(t.del_flag, '0') = '0'
              and (#{onlyOpen} = 0 or t.task_status != '40')
              and exists (select 1 from sys_dev_task_file f where f.task_id = t.task_id and f.file_id = #{fileId})
            """)
    int taskCount(@Param("fileId") String fileId, @Param("group") String group, @Param("onlyOpen") boolean onlyOpen);

    /**
     * 检查当前组派发是否已有人员或数据接收支线。
     * @param fileId 需求 ID
     * @param group 组编码
     * @return 未关闭组派发下面的支线数
     */
    @Select("""
            select count(*) from sys_file_assign a join sys_file_assign p on p.assign_id = a.parent_assign_id
            where p.file_id = #{fileId} and p.group_code = #{group} and p.assign_level = 'group'
              and coalesce(p.close_flag, '0') = '0'
            """)
    int lines(@Param("fileId") String fileId, @Param("group") String group);

    /**
     * 关闭指定组下尚未关闭的派发。
     * @param fileId 需求 ID
     * @param group 组编码
     * @param actor 当前账号
     * @param actorName 当前账号昵称
     * @param remark 关闭原因
     * @return 更新行数
     */
    @Update("""
            update sys_file_assign set close_flag = '1', close_by = #{actor}, close_by_name = #{actorName,jdbcType=NVARCHAR},
              close_time = getdate(), close_remark = #{remark,jdbcType=NVARCHAR}
            where file_id = #{fileId} and group_code = #{group} and assign_level = 'group'
              and coalesce(close_flag, '0') = '0'
            """)
    int close(@Param("fileId") String fileId, @Param("group") String group, @Param("actor") String actor,
              @Param("actorName") String actorName, @Param("remark") String remark);

    /**
     * 统计需求下仍未关闭的组级派发。
     * @param fileId 需求 ID
     * @return 进行中的组级派发数
     */
    @Select("""
            select count(*) from sys_file_assign where file_id = #{fileId}
              and assign_level = 'group' and coalesce(close_flag, '0') = '0'
            """)
    int openGroups(@Param("fileId") String fileId);

    /**
     * 锁定未删除组合的派发状态。
     * @param comboId 组合 ID
     * @return 组合状态
     */
    @Select("select status from sys_req_combo with (updlock, rowlock) where combo_id = #{comboId} and del_flag = '0'")
    String lockCombo(@Param("comboId") String comboId);

    /**
     * 将组合标记为已派到工业化组。
     * @param comboId 组合 ID
     * @param actor 派发人账号
     * @return 更新的组合数
     */
    @Update("""
            update sys_req_combo set status = '1', assign_id = null, assign_time = getdate(),
                    assign_by = #{actor}, group_code = 'industrial'
            where combo_id = #{comboId} and status = '0' and del_flag = '0'
            """)
    int assignCombo(@Param("comboId") String comboId, @Param("actor") String actor);

    /**
     * 新建派发记录的必要字段。
     * @author pigzhu
     */
    record Assignment(String id, String fileId, String group, String versionId, String level,
                      String parent, String line, String actor, String actorName, String remark) {}
}
