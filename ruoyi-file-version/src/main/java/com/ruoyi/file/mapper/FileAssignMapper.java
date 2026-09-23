package com.ruoyi.file.mapper;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.vo.DevAssignVo;
import com.ruoyi.file.domain.vo.LineVerifyVo;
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

    /**
     * 「开发组派发」页：查派到某个组、且主线仍在开发中（50）的需求，
     * 并带出它**已经分派到了哪些下辖组**。
     * <p>
     * V1.6 新增。第 2 层派发用：开发组派发组长看这个列表，
     * 再决定把哪条往下派到系统组 / 工业化组。
     *
     * @param groupCode 组编码（第 2 层传 {@code develop}）
     * @return 待分派列表（含已派子组聚合）
     */
    List<DevAssignVo> selectGroupPendingList(@Param("groupCode") String groupCode);

    /**
     * 记录上级验收（T27）：开发组派发组长验收整条线。
     * <p>
     * where 带 {@code upper_verify_time is null} —— 并发下只有一次生效，
     * 也避免把已验收的线重复改掉。
     *
     * @param assignId          人员级派发记录ID（一条线）
     * @param upperVerifyBy     验收人账号
     * @param upperVerifyName   验收人昵称
     * @param upperVerifyRemark 验收意见（可空）
     * @return 影响行数
     */
    int updateUpperVerify(@Param("assignId") String assignId,
                          @Param("upperVerifyBy") String upperVerifyBy,
                          @Param("upperVerifyName") String upperVerifyName,
                          @Param("upperVerifyRemark") String upperVerifyRemark);

    /**
     * T27：待**上级验收**的线 —— 开发组派发组长的待办。
     * <p>
     * 取子组（system / industrial）中：过程已被组派发人员全部验收完
     * （该线无 status != '2' 的过程）、且 `upper_verify_time` 为空、主线仍在 50 的线。
     *
     * @return 待验收的线
     */
    List<LineVerifyVo> selectPendingUpperVerifyLines();

    /**
     * 待派人：某叶子组已派到组、但还没派人（没有以该组级记录为 parent 的 staff 记录）的需求。
     * <p>
     * 2026-09-20 新增 —— 「我的任务」页的「待派人」Tab 用。
     * 派发人员不再需要进需求中心，派人就在自己的任务页完成。
     *
     * @param groupCode 叶子组编码（system / industrial / data）
     * @return 待派人列表
     */
    List<DevAssignVo> selectPendingStaffGroups(@Param("groupCode") String groupCode);

    /**
     * T13「更换开发人员」（2026-09-21 新增）：某叶子组下**还能换人**的线。
     * <p>
     * 四个条件：是人员级记录且**已指定人**（数据组的线未指定人、不在此列）、
     * 尚未被上级验收、主线仍在 50、且该线**还有未开始的过程**。
     * 全部已提交/已完成的线换人没有意义，不返回。
     *
     * @param groupCode 叶子组编码（system / industrial）
     * @return 可更换人员的线
     */
    List<DevAssignVo> selectReassignableStaffLines(@Param("lineTypes") java.util.List<String> lineTypes);

    /**
     * T13：把某条人员级派发的执行人换成另一个。
     * <p>
     * {@code where} 带旧人ID 做乐观锁 —— 并发下只有第一次生效，
     * 也避免两个人同时换时后写的把先写的覆盖掉。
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
     * T25 临时派单（2026-09-21 新增）：某叶子组下**可以返工**的线。
     * <p>
     * 条件是「这条线已经跑完」（名下过程全部 {@code '2'}）且主线在 50 / 60。
     * 没跑完的线不需要返工，直接往下做就行。
     *
     * @param groupCode 叶子组编码（system / industrial）
     * @return 可返工的线
     */
    List<DevAssignVo> selectReworkableLines(@Param("groupCode") String groupCode);

    /**
     * T25：某个组级记录名下的全部**线**（人员级 + 返工级）。
     * <p>
     * 原来的 {@code selectFileAssignList} 只能按单个 assign_level 等值过滤，
     * 而「一条线」既可能是常规派人（staff）也可能是返工开出来的（rework）——
     * 整单完成判定必须两者都算，否则返工线做完了需求也回不到 60。
     *
     * @param fileId          需求ID
     * @param parentAssignId  组级派发记录ID
     * @return 该组名下的全部线
     */
    List<FileAssign> selectLineAssigns(@Param("fileId") String fileId,
                                       @Param("parentAssignId") String parentAssignId);

    /**
     * S10（2026-09-23）：数据组这条线的「待收取 / 已收取」。
     * <p>
     * 口径（已用根目录 report.rpt 验证）：数据组的线就是
     * {@code sys_file_dev_process.line_type = 'data'}（全库唯一工序 data_deploy），
     * 由**工序状态**决定收没收 —— {@code status = '2'} 即已收取，其余为待收取。
     * <p>
     * 为什么不看 assign 层级：数据组在 DevGroupEnum 里是 self-service
     * （requiresStaff=false），但实际数据里 group / staff 两级记录**都存在**，
     * 拿层级当判据反而两边不讨好。
     * <p>
     * 返回 Map（不套 VO）：字段太多且高度重叠，用别名直接给前端，
     * 免得为一个列表再养一个 VO 类。
     *
     * @param done '1' 只看已收取；'0' 只看待收取
     */
    java.util.List<java.util.Map<String, Object>> selectDataGroupLines(@Param("done") String done);
}
