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

    /**
     * 写「任务 ↔ 需求表」关联（C-c / 2026-10-13）。
     * <p>
     * 三条线**统一**走这张表：工业化线 / 数据线一个任务一条；
     * 系统线将来一个任务对应项目下多张表（C-d）。
     * 幂等：已存在则跳过（不报错）。
     *
     * @param taskId   任务ID
     * @param fileId   需求表ID
     * @param createBy 操作人
     * @return 实际插入行数（已存在时为 0）
     */
    int insertTaskFile(@Param("taskId") Long taskId, @Param("fileId") String fileId,
                       @Param("createBy") String createBy);

    /**
     * 某任务关联的**全部需求表 ID**（阶段 2 / 2026-10-14）。
     * <p>
     * 任务结单时按它逐张推进需求状态；写结单日志也用它。
     * 无关联（临时建任务）时返回空列表。
     *
     * @param taskId 任务ID
     * @return file_id 列表；无关联时为空
     */
    java.util.List<String> selectFileIdsByTaskId(@Param("taskId") Long taskId);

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
     *
     * <p><b>2026-10-14（阶段 2.5）：当前无调用方。</b>
     * 收口判据已改为 {@link #countTaskByFileAndGroup}（按「文件 + 组」）——
     * 本方法按「来源组派发记录」算，多表任务只引用主表的组记录，
     * 其余表永远查到 0。保留作为回滚路径，验证通过后可清理。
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
   * S3.5：某需求 + 某支线下**已完结**的工序编码（2026-09-30）。
   * <p>
   * 用途：工序**串行**派发的判据 —— 「已完结」= {@code status='2'}（验收通过）
   * 或 {@code '9'}（已作废）；作废是终态，不该把后面的活卡死。
   * 未派过的工序在表里没有记录，自然不在结果里。
   */
  java.util.List<String> selectFinishedProcessCodes(@Param("fileId") String fileId,
                                                     @Param("lineType") String lineType);

  /**
   * 某需求 + 某支线下**已建过工序记录**的工序编码（不分状态，2026-10-08）。
   * <p>
   * 只要有过记录就算「派过」—— 已完成的、已作废的都算。
   * 两处用途：算「这条支线还有几道工序没派」（逐工序派人的可派判定）、
   * 以及挡重复派人（{@code dispatchTasks} 里那道校验）。
   * <p>
   * 原先这两处走的是 selectDispatchedProcessCodes（只看 '0'/'1'），
   * 已完成的工序因此从集合里消失、同一道工序能被重复派；
   * 2026-10-08 统一到本方法，那个只看在办的口径已无调用者、随之删除。
   */
  java.util.List<String> selectAllProcessCodes(@Param("fileId") String fileId,
                                               @Param("lineType") String lineType);

  /**
   * 某需求 + 某支线是否已有**已结单**的任务（2026-10-08）。
   * <p>
   * 用于「这条支线还该不该继续派工序」的判据：大于 0 说明这条线已结单，谁都不该再派。
   * <p>
   * 为什么不能只看工序表：一条支线可能在**一道工序都没建**的情况下就已经结单
   * （例如工业化线二选一时，没被选中的那条线做完就结束了），
   * 工序表里一点痕迹都没有，逐工序派人那边会把已结单的支线
   * （典型是 PPT测试）又列成可派。所以判据得看任务表。
   */
  int countClosedTaskByLine(@Param("fileId") String fileId,
                            @Param("lineType") String lineType);

  /**
   * 本需求 + 本支线是否**已有任务**（不限状态）（2026-10-13）。
   * <p>
   * 用于**工业化线二选一**：一条线被派发过，另一条就不能再派。
   * 与 {@link #countClosedTaskByLine} 的区别：后者只数已结单('40')，
   * 本方法只要任务存在就算 —— 二选一问的是「这条线被选过了吗」，
   * 而不是「它做完了吗」。
   *
   * @param fileId   需求ID
   * @param lineType 支线编码
   * @return 任务数（> 0 表示该支线已被选过）
   */
  int countTaskByFileAndLine(@Param("fileId") String fileId,
                             @Param("lineType") String lineType);

  /**
   * S3.5：**待派发**的需求 —— 已派到本组、但还没建过任何任务。
   * 即「派发过来、还没有在本线关联任务的需求表」。
   */
  java.util.List<DevAssignVo> selectPendingDispatchFiles(@Param("groupCode") String groupCode);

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
     * （{@code selectAllProcessCodes}）—— 只有真删掉了，
     * 这条支线才会重新出现在待派发列表里。
     *
     * @param taskId 任务ID
     * @return 删掉的工序行数
     */
    int deleteProcessesByTaskId(@Param("taskId") Long taskId);

    /**
     * 工序全部验收完毕 → 任务**直接结单**（40，2026-09-29）。
     * <p>
     * 自动收尾：最后一道工序验收通过时调，派发人员不必再点一次关闭。
     */
    int markTaskClosed(@Param("taskId") Long taskId, @Param("closeBy") String closeBy);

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

  /**
   * 「待我验收」页签**实际显示的行数**（2026-10-15）。
   *
   * <p>口径与页签渲染一致（两块表格行数之和）：
   * <ul>
   *   <li><b>系统线</b>：页签按**工序平铺**（一行一道工序）→ 数任务名下的待验收工序数；</li>
   *   <li><b>工业化线</b>：页签按**任务成行**（一行一个任务）→ 每个任务计 1。</li>
   * </ul>
   *
   * <p>外层 {@code exists} 先把「名下没有待验收工序」的任务滤掉 ——
   * 这正是页签 2026-10-15 新增的过滤（防误操作）。
   *
   * <p>为何不用 {@code selectPendingVerifyProcesses}（首页原先用的那个）：
   * 它只看 {@code p.status='1'} 与 {@code p.line_type}，
   * <b>不限定任务状态、也不要求工序挂在待验收任务上</b>。
   * 实测两套口径会分叉：一个工业化任务有两道待验收工序时，
   * 旧口径算 2、而页签只显 1 行。
   */
  int countUpperVerifyRows(@Param("groupCode") String groupCode);

  /**
   * S3.5：某来源派发记录名下**还没完成**的任务数（线关闭判定）。
   *
   * <p><b>2026-10-14（阶段 2.5）：当前无调用方。</b>
   * 见 {@link #countBySourceAssignId} 的说明 —— 已由
   * {@link #countUnfinishedTaskByFileAndGroup} 取代。保留作为回滚路径。
   */
  int countUnfinishedBySourceAssign(@Param("sourceAssignId") String sourceAssignId);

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

  /**
   * 某个需求表在某个组名下有多少个任务（阶段 2.5 / 2026-10-14）。
   * <p>
   * 与 {@link #countBySourceAssignId} 的区别：那个按「来源组派发记录」算，
   * 而多表任务只引用**主表**的组记录 —— 项目下其余表的组记录名下永远是 0 个任务，
   * 导致它们永远收不了口（停 50 且从待分派消失）。
   * 这个按「文件 + 组」算，经中间表覆盖该文件的所有任务都算在内。
   * <p>
   * 单表场景下两者结果相同（已用真实数据逐行核对）。
   */
  int countTaskByFileAndGroup(@Param("fileId") String fileId, @Param("groupCode") String groupCode);

  /**
   * 某个需求表在某个组名下**未结单**的任务数（阶段 2.5 / 2026-10-14）。
   * <p>
   * 与 {@link #countTaskByFileAndGroup} 配对：前者判「有没有开工」，
   * 这个判「是否全部做完」。口径同 {@link #countUnfinishedBySourceAssign}。
   */
  int countUnfinishedTaskByFileAndGroup(@Param("fileId") String fileId, @Param("groupCode") String groupCode);
}
