package com.hengbao.file.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询工作流使用的人员选择项及业务标签字典。
 * @author pigzhu
 */
@Mapper
public interface WorkflowLookupMapper {
    /**
     * 查询未删除账号的下拉选项。
     * @return 人员列表
     */
    @Select("select user_id, user_name, nick_name from sys_user where del_flag = '0' order by user_id")
    List<UserOption> users();

    /**
     * 查询指定角色的可用成员。
     * @param roleKey 成员角色标识
     * @return 人员列表
     */
    @Select("""
            select distinct u.user_id, u.user_name, u.nick_name
            from sys_user u join sys_user_role ur on ur.user_id = u.user_id
            join sys_role r on r.role_id = ur.role_id
            where r.role_key = #{roleKey} and r.del_flag = '0' and r.status = '0'
              and u.status = '0' and u.del_flag = '0'
            order by u.user_id
            """)
    List<UserOption> usersByRole(@Param("roleKey") String roleKey);

    /**
     * 查询仍可接收作废审批的指定审核人员。
     * @param userId 审核人员 ID
     * @return 审核人员选项
     */
    @Select("""
            select u.user_id, u.user_name, u.nick_name from sys_user u
            where u.user_id = #{userId} and u.status = '0' and u.del_flag = '0'
              and exists (select 1 from sys_user_role ur join sys_role r on r.role_id = ur.role_id
                          where ur.user_id = u.user_id and r.role_key = 'audit'
                            and r.del_flag = '0' and r.status = '0')
            """)
    UserOption reviewer(@Param("userId") long userId);

    /**
     * 查询有效的业务标签字典项。
     * @return 按字典顺序排列的标签
     */
    @Select("""
            select dict_label, dict_value from sys_dict_data
            where dict_type = 'sys_business_type' and status = '0'
            order by dict_sort, dict_code
            """)
    List<BusinessTag> businessTags();

    /**
     * 工作流人员选择项。
     * @author pigzhu
     */
    record UserOption(long userId, String userName, String nickName) {}

    /**
     * 需求业务标签的展示文本和存储值。
     * @author pigzhu
     */
    record BusinessTag(String dictLabel, String dictValue) {}
}
