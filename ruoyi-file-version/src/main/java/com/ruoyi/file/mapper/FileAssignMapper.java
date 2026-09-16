package com.ruoyi.file.mapper;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 派发记录 Mapper
 *
 * @author ruoyi
 */
public interface FileAssignMapper
{
    /**
     * 新增派发记录
     *
     * @param fileAssign 派发记录
     * @return 结果
     */
    int insertFileAssign(FileAssign fileAssign);

    /**
     * 按主键查询
     *
     * @param assignId 派发ID
     * @return 派发记录
     */
    FileAssign selectFileAssignById(String assignId);

    /**
     * 查询派发记录列表
     *
     * @param query 查询条件（fileId / lineType / assignLevel 等）
     * @return 派发记录集合
     */
    List<FileAssign> selectFileAssignList(FileAssign query);

    /**
     * 取某需求某线路下最新的组级派发记录
     *
     * @param query 需设置 fileId 与 lineType
     * @return 组级派发记录；不存在返回 null
     */
    FileAssign selectLatestGroupAssign(FileAssign query);

    /**
     * 按角色标识查用户（用于「派人」时按线路过滤开发人员）
     * <p>
     * 只返回**启用且未删除**的用户；同一用户挂多个角色时去重。
     * 放在 file 模块而非 {@code SysUserMapper}，避免改动 ruoyi-system 框架模块。
     *
     * @param roleKey 角色标识，如 {@code system} / {@code industrial}
     * @return 用户列表（仅含 user_id / user_name / nick_name）
     */
    List<SysUser> selectUsersByRoleKey(@Param("roleKey") String roleKey);
}
