package com.hengbao.system;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 查询系统管理所需的用户、角色和部门数据范围。
 * @author pigzhu
 */
@Mapper
public interface SystemDirectoryMapper {
    String ACTOR_ROLE = """
            from sys_user_role a
            join sys_role ar on ar.role_id = a.role_id
            join sys_user au on au.user_id = a.user_id
            where a.user_id = #{access.userId} and ar.role_id != 1 and ar.del_flag = '0' and ar.status = '0'
              and au.del_flag = '0' and au.status = '0'
              and exists (
                select 1 from sys_role_menu am join sys_menu m on m.menu_id = am.menu_id
                where am.role_id = ar.role_id and m.status = '0'
                  and (charindex(concat(',', #{access.permission}, ','),
                                 concat(',', replace(m.perms, ' ', ''), ',')) > 0
                    or charindex(',*:*:*,', concat(',', replace(m.perms, ' ', ''), ',')) > 0)
              )
            """;

    String DEPARTMENT_RANGE = """
            ar.data_scope = '1'
            or (ar.data_scope = '2' and exists (
                select 1 from sys_role_dept ad where ad.role_id = ar.role_id and ad.dept_id = d.dept_id
            ))
            or (ar.data_scope = '3' and d.dept_id = au.dept_id)
            or (ar.data_scope = '4' and (d.dept_id = au.dept_id
                or charindex(concat(',', au.dept_id, ','), concat(',', d.ancestors, ',')) > 0))
            """;

    String USER_RANGE = """
            and (#{access.admin} = 1 or exists (select 1
            """ + ACTOR_ROLE + """
              and (
            """ + DEPARTMENT_RANGE + """
                or (ar.data_scope = '5' and u.user_id = au.user_id)
              )
            ))
            """;

    String ROLE_RANGE = """
            and (#{access.admin} = 1 or (r.role_id != 1 and exists (select 1
            """ + ACTOR_ROLE + """
              and (ar.data_scope = '1' or exists (
                select 1 from sys_user_role ru join sys_user u on u.user_id = ru.user_id and u.del_flag = '0'
                join sys_dept d on d.dept_id = u.dept_id
                where ru.role_id = r.role_id and (
            """ + DEPARTMENT_RANGE + """
                )
              ))
            )))
            """;

    String USER_COLUMNS = """
            u.user_id, u.dept_id, u.user_name, u.nick_name, u.email, u.phonenumber, u.sex, u.avatar,
            u.status, u.del_flag, u.login_ip, u.login_date, u.pwd_update_date, u.create_by, u.create_time,
            u.update_by, u.update_time, u.remark
            """;

    String USER_FILTERS = """
            <if test="userName != null and userName != ''">and u.user_name like concat('%', #{userName}, '%')</if>
            <if test="phonenumber != null and phonenumber != ''">and u.phonenumber like concat('%', #{phonenumber}, '%')</if>
            <if test="status != null and status != ''">and u.status = #{status}</if>
            """;

    /**
     * 查询操作人数据范围内的有效账号，可按角色分配状态筛选。
     * @param access 操作人和当前接口权限
     * @param userName 登录账号搜索词
     * @param phonenumber 手机号码搜索词
     * @param status 账号状态
     * @param roleId 可选的角色 ID
     * @param allocated 为 true 时查已分配，为 false 时查未分配
     * @return 分页候选用户
     */
    @Select("<script> select " + USER_COLUMNS + """
            from sys_user u left join sys_dept d on d.dept_id = u.dept_id
            where u.del_flag = '0'
            """ + USER_RANGE + USER_FILTERS + """
            <if test="roleId != null">
                <if test="allocated == false">and u.user_id != 1</if>
                and <if test="allocated == false">not</if> exists (
                    select 1 from sys_user_role ur where ur.user_id = u.user_id and ur.role_id = #{roleId}
                )
            </if>
            order by u.user_id
            </script>
            """)
    List<Account> users(@Param("access") Access access, @Param("userName") String userName,
                        @Param("phonenumber") String phonenumber, @Param("status") String status,
                        @Param("roleId") Long roleId, @Param("allocated") boolean allocated);

    /**
     * 查找操作人数据范围内的有效账号。
     * @param access 操作人和当前接口权限
     * @param userId 用户 ID
     * @return 用户资料
     */
    @Select("select " + USER_COLUMNS + """
            from sys_user u left join sys_dept d on d.dept_id = u.dept_id
            where u.user_id = #{userId} and u.del_flag = '0'
            """ + USER_RANGE)
    Account visibleUser(@Param("access") Access access, @Param("userId") long userId);

    /**
     * 在事务内锁定用户主表行。
     * @param userId 用户 ID
     * @return 有效用户 ID
     */
    @Select("select user_id from sys_user with (updlock, rowlock) where user_id = #{userId} and del_flag = '0'")
    Long lockUser(@Param("userId") long userId);

    /**
     * 检查有效账号的名称、手机号码或邮箱是否重复。
     * @param user 待保存的账号
     * @return 冲突账号数
     */
    @Select("""
            select count(*) from sys_user with (updlock, holdlock)
            where del_flag = '0' and (#{userId,jdbcType=BIGINT} is null or user_id != #{userId,jdbcType=BIGINT})
              and (user_name = #{userName}
                   or (#{phonenumber,jdbcType=VARCHAR} != '' and phonenumber = #{phonenumber,jdbcType=VARCHAR})
                   or (#{email,jdbcType=VARCHAR} != '' and email = #{email,jdbcType=VARCHAR}))
            """)
    int countUserConflicts(Account user);

    /**
     * 查询操作人数据范围内的角色列表。
     * @param access 操作人和当前接口权限
     * @param roleId 可选的角色 ID
     * @param roleName 角色名称搜索词
     * @param roleKey 角色标识搜索词
     * @param status 可选的角色状态
     * @return 可访问的角色列表
     */
    @Select("""
            <script>
            select r.* from sys_role r where r.del_flag = '0'
            """ + ROLE_RANGE + """
            <if test="roleId != null">and r.role_id = #{roleId}</if>
            <if test="roleName != null and roleName != ''">and r.role_name like concat('%', #{roleName}, '%')</if>
            <if test="roleKey != null and roleKey != ''">and r.role_key like concat('%', #{roleKey}, '%')</if>
            <if test="status != null and status != ''">and r.status = #{status}</if>
            order by r.role_sort, r.role_id
            </script>
            """)
    List<SystemRole> roles(@Param("access") Access access, @Param("roleId") Long roleId,
                           @Param("roleName") String roleName, @Param("roleKey") String roleKey,
                           @Param("status") String status);

    /**
     * 检查目标部门是否属于操作人的可管理范围。
     * @param access 操作人和当前接口权限
     * @param deptId 部门 ID
     * @return 可访问的部门 ID
     */
    @Select("""
            select d.dept_id from sys_dept d
            where d.dept_id = #{deptId} and d.del_flag = '0'
              and (#{access.admin} = 1 or exists (select 1
            """ + ACTOR_ROLE + " and (" + DEPARTMENT_RANGE + ")))")
    Long visibleDepartment(@Param("access") Access access, @Param("deptId") long deptId);

    /**
     * 当前系统管理操作对应的账号和权限标识。
     * @author pigzhu
     */
    record Access(long userId, boolean admin, String permission) {}
}
