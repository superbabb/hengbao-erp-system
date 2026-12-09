package com.ruoyi.file.mapper;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.vo.DevAssignVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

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
     * 替换归档件后把该需求全部派发记录（含已关闭）的版本指向换成新版本。
     * 关闭信息的业务列为 close_flag / close_by / close_time / close_remark。
     *
     * @param fileId        需求表 ID
     * @param oldVersionIds 旧版本 ID
     * @param newVersionId  新版本 ID
     * @return 更新行数
     */
    int rebindAssignVersion(@Param("fileId") String fileId,
                            @Param("newVersionId") String newVersionId,
                            @Param("oldVersionIds") java.util.List<String> oldVersionIds);

    /**
     * 按角色标识查用户（用于「派人」时按线路过滤开发人员）。
     * <p>
     * 只返回启用且未删除的用户；同一用户挂多个角色时去重。
     *
     * @param roleKey 角色标识，如 {@code system} / {@code industrial}
     * @return 用户列表（仅含 user_id / user_name / nick_name）
     */
    List<SysUser> selectUsersByRoleKey(@Param("roleKey") String roleKey);

    /**
     * 待派人：某叶子组已派到组、但还没派人（没有以该组级记录为 parent 的 staff 记录）的需求。
     *
     * @param groupCode 叶子组编码（system / industrial / data）
     * @return 待派人列表
     */
    List<DevAssignVo> selectPendingStaffGroups(@Param("groupCode") String groupCode);

    /**
     * 某叶子组下还能换人的线（人员级记录、已指定人、尚未被上级验收、主线仍在 50、还有未开始的过程）。
     *
     * @param groupCode 叶子组编码（system / industrial）
     * @return 可更换人员的线
     */
    List<DevAssignVo> selectReassignableStaffLines(@Param("lineTypes") List<String> lineTypes);

    /**
     * 把某条人员级派发的执行人换成另一个（where 带旧人ID 做乐观锁）。
     *
     * @param assignId          人员级派发记录ID（一条线）
     * @param oldDevUserId      当前执行人ID（乐观锁比对）
     * @param newDevUserId      新执行人ID
     * @param newDevUserName    新执行人账号
     * @param newDevUserNickName 新执行人昵称
     * @return 影响行数；0 表示这条线的人员已被别人改过
     */
    int updateStaffAssignee(@Param("assignId") String assignId,
                            @Param("oldDevUserId") Long oldDevUserId,
                            @Param("newDevUserId") Long newDevUserId,
                            @Param("newDevUserName") String newDevUserName,
                            @Param("newDevUserNickName") String newDevUserNickName);

    /**
     * 某叶子组下可以返工的线（名下过程全部 {@code '2'} 且主线在 50 / 60）。
     *
     * @param groupCode 叶子组编码（system / industrial）
     * @return 可返工的线
     */
    List<DevAssignVo> selectReworkableLines(@Param("groupCode") String groupCode);

    /**
     * 某叶子组下可以返工的任务：任务已结单（{@code task_status='40'}）。
     *
     * @param groupCode 叶子组编码（system / industrial）
     * @return 可返工的任务，任务级返工行
     */
    List<DevAssignVo> selectReworkableTasks(@Param("groupCode") String groupCode);

    /**
     * 工业化组可返工的任务：任务下至少有一道工序已完成。
     * <p>
     * 不要求整条线结单 —— 某道工序完成但不符合开下一道的要求时，
     * 要从该道重做，不必等整个任务跑完。
     *
     * @param groupCode 组编码
     * @return 可返工的任务行（taskId 有值）
     */
    List<DevAssignVo> selectReworkableTasksByGroup(@Param("groupCode") String groupCode);

    /**
     * 可更换开发人员的任务（一行 = 一个任务）。
     * <p>
     * 一次派 N 张表会建 N 道同编码工序，按任务聚合后换人整批生效；
     * 返回行的 {@code processId} 是代表工序，供后端定位整批。
     *
     * @param groupCode      组编码
     * @param includeStarted 工序已开工的任务是否也列出（ industrialized 组为 true，系统组为 false）
     * @return 可更换人员的任务
     */
    List<DevAssignVo> selectReassignableTasks(@Param("groupCode") String groupCode,
                                              @Param("includeStarted") boolean includeStarted);

    /**
     * 某个组级记录名下的全部线（人员级 + 返工级）。
     *
     * @param fileId          需求ID
     * @param parentAssignId  组级派发记录ID
     * @return 该组名下的全部线
     */
    List<FileAssign> selectLineAssigns(@Param("fileId") String fileId,
                                       @Param("parentAssignId") String parentAssignId);

    /**
     * 数据组这条线的「待收取 / 已收取」，由工序状态决定（{@code status = '2'} 为已收取）。
     * <p>
     * 返回 Map 而不套 VO：字段与需求行高度重叠，用别名直接给前端。
     *
     * @param done '1' 只看已收取；'0' 只看待收取
     */
    List<Map<String, Object>> selectDataGroupLines(@Param("done") String done);

    /* ================================================================
       关闭派发
       ================================================================ */

    /**
     * 关闭一条组级派发记录（只打标记，不删记录）。
     * <p>
     * where 带 close_flag 做幂等：重复提交只有第一次生效。
     *
     * @param assignId     组级派发记录 ID
     * @param closeBy      关闭人账号
     * @param closeByName  关闭人昵称
     * @param closeRemark  关闭原因（可空）
     * @return 影响行数；0 表示记录不存在或已关闭
     */
    int closeGroupAssign(@Param("assignId") String assignId,
                         @Param("closeBy") String closeBy,
                         @Param("closeByName") String closeByName,
                         @Param("closeRemark") String closeRemark);

    /**
     * 项目下全部需求表 ID（未删除、非文件夹）。
     * <p>
     * 系统组待分派按项目聚合显示，关闭时按项目展开到每张表。
     *
     * @param projectId 项目 ID
     * @return 需求表 ID 列表
     */
    List<String> selectFileIdsByProjectId(@Param("projectId") String projectId);

    /**
     * 某需求表名下尚未关闭的组级派发记录数（可排除一条）。
     * <p>
     * 用于判定关闭后需求表是否还能回到「已归档」：
     * 还有别的组在跑就不能回退。
     *
     * @param fileId         需求表 ID
     * @param excludeAssignId 排除的记录 ID（可空）
     * @return 未关闭的组级记录数
     */
    int countOpenGroupAssignByFile(@Param("fileId") String fileId,
                                   @Param("excludeAssignId") String excludeAssignId);
}
