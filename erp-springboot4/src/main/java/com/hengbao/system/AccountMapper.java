package com.hengbao.system;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
 * 访问系统账号、角色、权限和菜单，并维护登录记录。
 * @author pigzhu
 */
@Mapper
public interface AccountMapper extends BaseMapper<Account> {
    /**
     * 查询账号关联的启用且未删除的角色标识。
     * @param userId 用户 ID
     * @return 去重后的角色标识列表
     */
    @Select("""
        select distinct r.role_key
        from sys_user_role ur join sys_role r on r.role_id = ur.role_id
        where ur.user_id = #{userId} and r.status = '0' and r.del_flag = '0'
        """)
    List<String> roleKeys(@Param("userId") long userId);

    /**
     * 查询账号通过有效非管理员角色获得的菜单权限。
     * @param userId 用户 ID
     * @return 去重后的权限标识列表
     */
    @Select("""
        select distinct m.perms
        from sys_user_role ur join sys_role r on r.role_id = ur.role_id
        join sys_role_menu rm on rm.role_id = ur.role_id
        join sys_menu m on m.menu_id = rm.menu_id
        where ur.user_id = #{userId} and r.status = '0' and r.del_flag = '0'
          and r.role_id != 1 and m.status = '0'
        """)
    List<String> permissions(@Param("userId") long userId);

    /**
     * 查询账号可见的启用目录和菜单。
     * @param userId 用户 ID
     * @param admin 传入 1 时查询所有启用目录和菜单
     * @return 按父菜单和配置顺序返回的菜单记录
     */
    @Select("""
        select distinct m.menu_id, m.parent_id, m.menu_name, m.path, m.component, m.query,
               m.route_name, m.visible, m.is_frame, m.is_cache, m.menu_type, m.icon, m.order_num
        from sys_menu m
        where m.menu_type in ('M', 'C') and m.status = '0'
          and (#{admin} = 1 or exists (
              select 1 from sys_role_menu rm join sys_user_role ur on ur.role_id = rm.role_id
              join sys_role r on r.role_id = ur.role_id
              where rm.menu_id = m.menu_id and ur.user_id = #{userId} and r.status = '0'
          ))
        order by m.parent_id, m.order_num
        """)
    List<MenuRoute> menuRoutes(@Param("userId") long userId, @Param("admin") int admin);

    /**
     * 按配置键读取系统参数。
     * @param key 系统配置键
     * @return 配置值，未配置时为 null
     */
    @Select("select top 1 config_value from sys_config where config_key = #{key}")
    String configValue(@Param("key") String key);

    /**
     * 按部门 ID 查询部门名称。
     * @param deptId 部门 ID
     * @return 部门名称，记录不存在时为 null
     */
    @Select("select dept_name from sys_dept where dept_id = #{deptId}")
    String departmentName(@Param("deptId") Long deptId);

    /**
     * 更新账号最近登录的 IP 和时间。
     * @param userId 用户 ID
     * @param ip 本次登录的客户端 IP
     * @return 受影响的用户记录数
     */
    @Update("update sys_user set login_ip = #{ip}, login_date = getdate() where user_id = #{userId}")
    int updateLogin(@Param("userId") long userId, @Param("ip") String ip);

    /**
     * 保存一次登录结果及来源信息。
     * @param userName 登录账号
     * @param status 登录结果状态码
     * @param ip 客户端 IP
     * @param message 登录结果说明
     */
    @Insert("""
        insert into sys_logininfor (user_name, status, ipaddr, login_location, browser, os, msg, login_time)
        values (#{userName}, #{status}, #{ip}, '', '', '', #{message}, getdate())
        """)
    void recordLogin(@Param("userName") String userName, @Param("status") String status,
                     @Param("ip") String ip, @Param("message") String message);
}
