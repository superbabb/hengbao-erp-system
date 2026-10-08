package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.vo.DevAssignVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 开发任务台账 Mapper（第三阶段 S2，2026-09-22）。
 *
 * @author ruoyi
 */
public interface SysDevTaskMapper
{
    /** 按主键查询 */
    SysDevTask selectSysDevTaskById(Long taskId);

    /** 列表查询（带筛选；排序见 XML —— 默认按期望完成时间升序） */
    List<SysDevTask> selectSysDevTaskList(SysDevTask query);

    /** 新增 */
    int insertSysDevTask(SysDevTask task);

    /** 修改（按 taskId；只更新非空字段） */
    int updateSysDevTask(SysDevTask task);

    /**
     * 按主键删除（软删：置 del_flag='1'）。
     * <p>
     * 不物理删除 —— 任务上挂着验收与结单痕迹，删了历史就断了。
     */
    int deleteSysDevTaskById(Long taskId);

    /**
     * 取当天某前缀下**已用的最大任务编号**，供编号生成器推算下一个序号。
     * <p>
     * 例：传 {@code DS180907-} 返回 {@code DS180907-02}。
     * 没有则返回 null。
     *
     * @param prefix 形如 {@code DS180907-}（前缀 + 日期 + 连字符）
     * @return 最大的编号；无记录返回 null
     */
    String selectMaxTaskNoByPrefix(@Param("prefix") String prefix);

    /**
     * 按「来源派发记录」统计已有任务数 —— **幂等判据**。
     * <p>
     * 审核派到系统组时自动建任务；若同一来源重复触发（重试、返工后再派），
     * 靠这个数挡住，避免重复建。
     *
     * @param sourceAssignId 来源派发记录ID
     * @return 已有任务数
     */
  int countBySourceAssignId(@Param("sourceAssignId") String sourceAssignId);

  /**
   * 按角色标记取启用用户 —— 派发任务时的人员下拉。
   * <p>
   * 与 {@code FileAssignMapper.selectUsersByRoleKey} 同构，但独立一份：
   * 那个查询的调用方要 {@code assign:staff} 权限，任务这边是 {@code dev:task:*} 一组人，
   * 复用会把权限绑死。**列名务必写驼峰别名** ——
   * 本工程 mapUnderscoreToCamelCase 是关的，下划线列名会映射不到、返回一堆 null
   * （2026-09-20 在派人下拉上踩过这个坑）。
   *
   * @param roleKey 角色标记，如 {@code system}
   * @return 用户列表
   */
  java.util.List<com.ruoyi.common.core.domain.entity.SysUser> selectUsersByRoleKey(@Param("roleKey") String roleKey);

  /**
   * S3.5：某需求 + 某支线下**已建过任务**的工序编码。
   * 「待派发」靠它算还剩哪些工序没派人；重复派人时也靠它挡。
   */
  /**
   * 某需求 + 某支线下**还在办**的工序编码（2026-09-22； 2026-10-08 收紧口径）。
   * <p>
   * ⚠ 口径：只看**未完结**（'0' 待完成 / '1' 待验收）的。
   * 已完成的（'2'）与已作废的（'9'）**不算** —— 否则临时派单 / 返工时
   * 整条线都成了「已派」，前端把选人框全置灰，没法重新派人。
   */
  java.util.List<String> selectDispatchedProcessCodes(@Param("fileId") String fileId,
                                                      @Param("lineType") String lineType);

  /**
   * S3.5：某需求 + 某支线下**已完结**的工序编码（2026-09-30）。
   * <p>
   * 用途：工序**串行**派发的判据 —— 「已完结」= {@code status='2'}（验收通过）
   * 或 {@code '9'}（已作废）；作废是终态，不该把后面的活卡死。
   * 未派过的工序在表里没有记录，自然不在结果里。
   */
  java.util.List<String> selectFinishedProcessCodes(@Param("fileId") String fileId,
                                                     @Param("lineType") String lineType);

  /**
   * 某需求 + 某组下**已建过任务**的支线编码（2026-09-30）。
   * <p>
   * 用途：派发人员点「本组不再派发」时，算出还没派过的支线，
   * 给它们各建一个已结单的空任务，把支线数补齐 —— 需求就不再赖在待分派里。
   */
  java.util.List<String> selectDispatchedLineTypes(@Param("fileId") String fileId,
                                                   @Param("groupCode") String groupCode);

  /**
   * 某需求 + 某支线下**已建过工序记录**的工序编码（不分状态，2026-10-08）。
   * <p>
   * 与 {@code selectDispatchedProcessCodes}（只看在办的）不同：这个连已完成的也算，
   * 用途是算「这条支线还有几道工序没派」——「不再派发」收口前要拿它把关，
   * 否则会把一条还没派完的线给收掉。
   */
  java.util.List<String> selectAllProcessCodes(@Param("fileId") String fileId,
                                               @Param("lineType") String lineType);

  /**
   * 某需求 + 某支线是否已有**已结单**的任务（2026-10-08）。
   * <p>
   * 「本组不再派发」是给没动过的支线建一个已结单('40')的空任务来占位 ——
   * 空任务在工序表里没有任何记录，所以光看工序记录判断不出这条线已经关了，
   * 逐工序派人那边会把已经收口的支线（如 PPT测试）又列成可派。
   * 派发前拿这个数把关：大于 0 说明这条线已结单，谁都不该再派。
   */
  int countClosedTaskByLine(@Param("fileId") String fileId,
                            @Param("lineType") String lineType);

  /**
   * S3.5：**待派发**的需求 —— 已派到本组、但还没建过任何任务。
   * 即「派发过来、还没有在本线关联任务的需求表」。
   */
  java.util.List<DevAssignVo> selectPendingDispatchFiles(@Param("groupCode") String groupCode,
            @Param("lineCount") int lineCount);

    /**
     * 临时派单的可选需求（S3.5 / 2026-09-22）：已归档、未删除，关键词模糊匹配。
     * <p>
     * 与 selectPendingDispatchFiles 不同，这里**不看有没有派到本组** ——
     * 临时派单的语义就是「主动挑一个需求来干」。
     */
    java.util.List<DevAssignVo> searchDispatchableFiles(@Param("keyword") String keyword);

    /**
     * 该任务下**还没验收完**的工序数（S3.5 第 2 项）：0 = 工序全部已验收。
     */
    int countUnfinishedByTaskId(@Param("taskId") Long taskId);

    /**
     * 某任务下**已完结**的工序数（2026-09-30）。
     * <p>
     * 与支线定义的总工序数比较，判断任务能不能自动结单 ——
     * 不能用 {@link #countUnfinishedByTaskId} 反推，因为串行派发时
     * 未派的工序还没有记录，未完成数会假报 0。
     * 「完结」= {@code status='2'}（验收通过）或 {@code '9'}（已作废）。
     */
    int countFinishedByTaskId(@Param("taskId") Long taskId);

    /**
     * S11（2026-09-22）：删除重派时清掉该任务下的全部工序。
     * <p>
     * 工序表没有软删标记，而「待派发」的判据是查工序表
     * （{@code selectDispatchedProcessCodes}）—— 只有真删掉了，
     * 这条支线才会重新出现在待派发列表里。
     *
     * @param taskId 任务ID
     * @return 删掉的工序行数
     */
    int deleteProcessesByTaskId(@Param("taskId") Long taskId);

    /**
     * 工序全部验收完毕 → 任务进入「待结单」（S3.5 第 2 项）。
     * <p>
     * where 带 {@code task_status = '20'}，所以重复调用是幂等的 ——
     * 不会把已经结单的任务又拉回来。
     */
    int markTaskToClose(@Param("taskId") Long taskId, @Param("updateBy") String updateBy);

    /**
     * 工序全部验收完毕 → 任务**直接结单**（40，2026-09-29）。
     * <p>
     * 与 {@link #markTaskToClose}（只推到 30 待结单）的区别：这个是自动收尾，
     * 最后一道工序验收通过时调，派发人员不必再点一次关闭。
     */
    int markTaskClosed(@Param("taskId") Long taskId, @Param("closeBy") String closeBy);

    /**
     * 任务级「一次性提交完成」：把该任务下还没开始的工序都置为「待验收」(1)。
     * <p>
     * 只动 {@code status='0'} 的，所以重复点不会把已验收的工序拉回来。
     */
    int submitProcessesByTaskId(@Param("taskId") Long taskId, @Param("remark") String remark);

    /**
     * 该任务下派给某人的工序数（S3.5 第 2 项）：>0 才有权提交 / 写备注。
     */
    int countMyProcessesByTaskId(@Param("taskId") Long taskId, @Param("userId") Long userId);

    /**
     * 我的任务（S3.5 第 2 项 / 2026-09-22）：按**工序负责人**筛，不是任务负责人。
     * <p>
     * 一任务多工序后，任务上的 develop_user_id 多工序时是空的，用它筛会漏。
     *
     * @param processStatus 工序状态（'0' 未开始 / '1' 待验收）；为空则不限
     * @param statusIn      任务状态，逗号多值；为空则不限
     */
    java.util.List<SysDevTask> selectMyTasksByProcess(@Param("userId") Long userId,
            @Param("processStatus") String processStatus,
            @Param("statusIn") String statusIn);

  /** S3.5：**待验收**的任务 —— 状态 30 且名下至少有一道工序已验收（各组派发人员的「待我验收」） */
  java.util.List<SysDevTask> selectPendingUpperVerifyTasks(@Param("groupCodes") java.util.List<String> groupCodes);

  /** S3.5：某来源派发记录名下**还没完成**的任务数（线关闭判定） */
  int countUnfinishedBySourceAssign(@Param("sourceAssignId") String sourceAssignId);

  /** S3.5：按需求 + 支线统计未完成任务数（线关闭判定的另一条口径） */
  int countUnfinishedByFileAndLine(@Param("fileId") String fileId, @Param("lineType") String lineType);

  /**
   * S11（2026-09-22）：按「需求 + 支线」找那条线**尚未结单**的任务。
   * <p>
   * 为什么不用 taskId：「待派人」页签的行数据是 {@code DevAssignVo}，它只带
   * fileId / lineType，**没有 taskId** —— 前端拿不到任务ID。
   * 而 S3.5 的结构是「一条线一个任务」，所以 fileId + lineType 恰好唯一确定一个任务。
   *
   * @return 未结单的任务；不存在时返回 null
   */
  SysDevTask selectUnfinishedByFileAndLine(@Param("fileId") String fileId, @Param("lineType") String lineType);
}
