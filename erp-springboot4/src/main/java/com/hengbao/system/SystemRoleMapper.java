package com.hengbao.system;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 管理系统角色及其用户、菜单和部门关联。
 * @author pigzhu
 */
@Mapper
public interface SystemRoleMapper extends BaseMapper<SystemRole> {
    /**
     * 锁定有效角色供事务内修改。
     * @param roleId 角色 ID
     * @return 角色记录，不存在时为 null
     */
    @Select("select * from sys_role with (updlock, rowlock) where role_id = #{roleId} and del_flag = '0'")
    SystemRole lock(@Param("roleId") long roleId);

    /**
     * 检查指定角色标识或名称是否与另一有效角色重复。
     * @param role 角色信息及可选的待更新 ID
     * @return 冲突角色数
     */
    @Select("""
            select count(*) from sys_role with (updlock, holdlock)
            where del_flag = '0' and (#{roleId,jdbcType=BIGINT} is null or role_id != #{roleId,jdbcType=BIGINT})
              and (role_name = #{roleName} or role_key = #{roleKey})
            """)
    int countConflicts(SystemRole role);

    /**
     * 查询分配给用户的未删除角色 ID。
     * @param userId 用户 ID
     * @return 用户角色 ID 列表
     */
    @Select("""
            select ur.role_id from sys_user_role ur join sys_role r on r.role_id = ur.role_id
            where ur.user_id = #{userId} and r.del_flag = '0' order by r.role_sort, r.role_id
            """)
    List<Long> userRoleIds(@Param("userId") long userId);

    /**
     * 统计角色已关联的账号数。
     * @param roleId 角色 ID
     * @return 用户关联数
     */
    @Select("select count(*) from sys_user_role where role_id = #{roleId}")
    int countMembers(@Param("roleId") long roleId);

    /**
     * 删除用户的全部角色关联。
     * @param userId 用户 ID
     */
    @Delete("delete from sys_user_role where user_id = #{userId}")
    void clearUserRoles(@Param("userId") long userId);

    /**
     * 删除用户的全部岗位关联。
     * @param userId 用户 ID
     */
    @Delete("delete from sys_user_post where user_id = #{userId}")
    void clearUserPosts(@Param("userId") long userId);

    /**
     * 为用户建立一条角色关联，重复分配时保留现有记录。
     * @param userId 用户 ID
     * @param roleId 角色 ID
     */
    @Insert("""
            insert into sys_user_role (user_id, role_id)
            select #{userId}, #{roleId} where not exists (
                select 1 from sys_user_role with (updlock, holdlock)
                where user_id = #{userId} and role_id = #{roleId}
            )
            """)
    void assign(@Param("userId") long userId, @Param("roleId") long roleId);

    /**
     * 取消一条用户和角色的关联。
     * @param userId 用户 ID
     * @param roleId 角色 ID
     * @return 删除行数
     */
    @Delete("delete from sys_user_role where user_id = #{userId} and role_id = #{roleId}")
    int unassign(@Param("userId") long userId, @Param("roleId") long roleId);

    /**
     * 删除角色的菜单关联。
     * @param roleId 角色 ID
     */
    @Delete("delete from sys_role_menu where role_id = #{roleId}")
    void clearRoleMenus(@Param("roleId") long roleId);

    /**
     * 删除角色的自定义数据权限部门关联。
     * @param roleId 角色 ID
     */
    @Delete("delete from sys_role_dept where role_id = #{roleId}")
    void clearRoleDepartments(@Param("roleId") long roleId);

    /**
     * 为角色设置一个存在的菜单。
     * @param roleId 角色 ID
     * @param menuId 菜单 ID
     * @return 新增关联数
     */
    @Insert("""
            insert into sys_role_menu (role_id, menu_id)
            select #{roleId}, menu_id from sys_menu where menu_id = #{menuId}
            """)
    int assignMenu(@Param("roleId") long roleId, @Param("menuId") long menuId);

    /**
     * 读取角色已授予的有效菜单权限。
     * @param roleId 角色 ID
     * @return 权限标识列表
     */
    @Select("""
            select distinct m.perms from sys_role_menu rm join sys_menu m on m.menu_id = rm.menu_id
            where rm.role_id = #{roleId} and m.status = '0' and m.perms is not null
            """)
    List<String> rolePermissions(@Param("roleId") long roleId);
}
