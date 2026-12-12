package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.vo.DevAssignVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 开发任务台账 Mapper。
 *
 * @author ruoyi
 */
public interface SysDevTaskMapper
{
    /** 按主键查询 */
    SysDevTask selectSysDevTaskById(Long taskId);

    /**
     * 同项目下是否已有更早的任务。
     * <p>
     * 用于判定本次任务是「新单」还是「升级」：没有更早的任务即该项目的第一个任务。
     */
    int countEarlierTasksInProject(@Param("projectId") String projectId, @Param("taskId") Long taskId);

    /** 列表查询（带筛选；排序见 XML —— 默认按期望完成时间升序） */
    List<SysDevTask> selectSysDevTaskList(SysDevTask query);

    /**
     * 该需求表在某支线上还未结单的任务（取任务号最大的一条）。
     * <p>
     * 系统线一项目多任务后，用来判定「本次派发是往已有任务里追加工序，还是新开一条」：
     * 同一张表分步派工序沿用同一条任务；上一批已结单后再派则新开。
     *
     * @param fileId   需求表 ID
     * @param lineType 支线编码
     * @return 未结单任务；没有则 {@code null}
     */
    List<SysDevTask> selectOpenTaskByFileAndLine(@Param("fileId") String fileId,
                                                @Param("lineType") String lineType);

    /**
     * 某组合 + 某支线的未结单任务。工业化组按组合派发时用它防重：
     * 同一组合同一支线只能有一条未结单任务，不同组合可以并行。
     */
    List<SysDevTask> selectOpenTaskByCombo(@Param("comboId") String comboId,
                                           @Param("lineType") String lineType);

    /** 组合下全部未结单任务（不限支线），终止组合用 */
    List<SysDevTask> selectOpenTasksOfCombo(@Param("comboId") String comboId);

    /**
     * 某工业化单在指定支线上的未结单任务。
     * 同一版本可以有多张单，每张单各用自己的任务。
     */
    List<SysDevTask> selectOpenTasksByParam(@Param("paramId") String paramId,
                                            @Param("lineType") String lineType);

    /**
     * 某派发记录下的未结单任务（不限支线）。
     * <p>
     * 工业化组同一张表可能有新旧版本两条任务并行，
     * 任务靠 source_assign_id 挂着具体那条派发记录，用它能精确定位。
     *
     * @param fileId         需求表 ID
     * @param sourceAssignId 组级派发记录 ID
     * @return 未结单任务；无则空列表
     */
    List<SysDevTask> selectOpenTaskBySourceAssign(@Param("fileId") String fileId,
                                                  @Param("sourceAssignId") String sourceAssignId);

    /** 某组合的任务总数（不限状态） */
    int countTaskByCombo(@Param("comboId") String comboId);

    /** 某组合未结单的任务数 */
    int countUnfinishedTaskByCombo(@Param("comboId") String comboId);

    /**
     * 某需求 + 某支线最近的一条任务（不限状态）。
     * <p>
     * 用于判断「这条线历史上跑过没有」。返回非 null 但没有未结单任务时，
     * 说明上一轮已结束，再派就是开新一轮。
     */
    SysDevTask selectTaskByFileAndLine(@Param("fileId") String fileId,
                                       @Param("lineType") String lineType);

    /**
     * 管理员全部任务：单页查询（期望完成时间降序），走 OFFSET/FETCH 自行分页。
     * 入参 params 需含 offset / limit，可选 keyword。
     */
    List<SysDevTask> selectTaskPageForAdmin(SysDevTask query);

    /** 管理员全部任务：总条数（与 selectTaskPageForAdmin 同条件） */
    long countTasksForAdmin(SysDevTask query);

    /** 新增 */
    int insertSysDevTask(SysDevTask task);

    /**
     * 写「任务 ↔ 需求表」关联，三条线统一走这张表；已存在则跳过（不报错）。
     *
     * @param taskId   任务ID
     * @param fileId   需求表ID
     * @param createBy 操作人
     * @return 实际插入行数（已存在时为 0）
     */
    int insertTaskFile(@Param("taskId") Long taskId, @Param("fileId") String fileId,
                       @Param("createBy") String createBy);

    /**
     * 解除任务与需求表的关联（编辑任务时移除表）。
     *
     * @return 删除行数
     */
    int deleteTaskFile(@Param("taskId") Long taskId, @Param("fileId") String fileId);

    /**
     * 某任务关联的全部需求表 ID；无关联时返回空列表。
     *
     * @param taskId 任务ID
     * @return file_id 列表；无关联时为空
     */
    java.util.List<String> selectFileIdsByTaskId(@Param("taskId") Long taskId);

    /** 修改（按 taskId；只更新非空字段） */
    int updateSysDevTask(SysDevTask task);

    /**
     * 按主键删除（软删：置 del_flag='1'）。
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
     * 按「来源派发记录」统计已有任务数（幂等判据，暂无调用方）。
     *
     * @param sourceAssignId 来源派发记录ID
     * @return 已有任务数
     */
  int countBySourceAssignId(@Param("sourceAssignId") String sourceAssignId);

  /**
   * 按角色标记取启用用户 —— 派发任务时的人员下拉。
   * <p>
   * 列名需写驼峰别名（本工程 mapUnderscoreToCamelCase 为关）。
   *
   * @param roleKey 角色标记，如 {@code system}
   * @return 用户列表
   */
  java.util.List<com.ruoyi.common.core.domain.entity.SysUser> selectUsersByRoleKey(@Param("roleKey") String roleKey);

  /**
   * 某需求 + 某支线下已完结的工序编码（{@code status='2'} 或 {@code '9'}）。
   */
  java.util.List<String> selectFinishedProcessCodes(@Param("fileId") String fileId,
                                                     @Param("lineType") String lineType);

  /**
   * 某需求 + 某支线下已建过工序记录的工序编码（不分状态）。
   */
  java.util.List<String> selectAllProcessCodes(@Param("fileId") String fileId,
                                               @Param("lineType") String lineType);

  /**
   * 某任务 + 某支线下已建过工序记录的工序编码（不分状态）。
   * <p>
   * 与 {@link #selectAllProcessCodes} 的区别：那个按需求表查、跨轮次；
   * 这个只认本轮任务，旧轮记录不会挡新轮派发。
   */
  java.util.List<String> selectProcessCodesByTask(@Param("taskId") Long taskId,
                                                  @Param("lineType") String lineType);

  /**
   * 同上，但排除被派发人员「结束本线」跳过的工序（{@code '9' + 【不适用】}）。
   * <p>
   * 派发判重用这个：被跳过的工序应当允许重新派发，不应报「已经派过人了」。
   */
  java.util.List<String> selectActiveProcessCodesByTask(@Param("taskId") Long taskId,
                                                        @Param("lineType") String lineType);

  /**
   * 某任务 + 某支线下已完结的工序编码（{@code status='2'} 或 {@code '9'}）。
   * <p>
   * 工序串行校验用：只看本轮，旧轮已完成的前置不能替本轮开路。
   */
  java.util.List<String> selectFinishedCodesByTask(@Param("taskId") Long taskId,
                                                   @Param("lineType") String lineType);

  /**
   * 本需求 + 本支线是否已有任务（不限状态），用于工业化线二选一。
   *
   * @param fileId   需求ID
   * @param lineType 支线编码
   * @return 任务数（> 0 表示该支线已被选过）
   */
  int countTaskByFileAndLine(@Param("fileId") String fileId,
                             @Param("lineType") String lineType);

  /**
   * 待派发的需求 —— 已派到本组、但还没建过任何任务的需求表。
   */
  java.util.List<DevAssignVo> selectPendingDispatchFiles(@Param("groupCode") String groupCode);

  /** 与 {@link #selectPendingDispatchFiles} 同口径的行数，供首页角标 */
  int countPendingDispatchFiles(@Param("groupCode") String groupCode);

    /**
     * 临时派单的可选需求：已归档、未删除，关键词模糊匹配（不看是否派到本组）。
     *
     * @param keyword   关键词
     * @param groupCode 当前派发组；非空时排除本组已在进行中的表
     */
    java.util.List<DevAssignVo> searchDispatchableFiles(@Param("keyword") String keyword,
                                                        @Param("groupCode") String groupCode);

    /**
     * 同项目下的其他已归档需求表（临时派单多选的「一起派」候选）。
     *
     * @param projectId     项目 ID
     * @param excludeFileId 排除当前表
     * @return 候选表（含 inProgress 标记）
     */
    java.util.List<DevAssignVo> searchArchivedByProject(@Param("projectId") String projectId,
                                                        @Param("excludeFileId") String excludeFileId);

    /**
     * 可加入某任务的需求表候选（编辑任务时「添加需求表」用）。
     * <p>
     * 已归档及以上、未删除、不是文件夹；排除已在本任务里的，
     * 以及已在同支线其他未结单任务里的。
     *
     * @param lineType 任务支线
     * @param taskId   当前任务ID
     * @param keyword  关键词（可空）
     */
    java.util.List<DevAssignVo> searchAttachableFiles(@Param("lineType") String lineType,
                                                      @Param("taskId") Long taskId,
                                                      @Param("keyword") String keyword);

    /**
     * 该任务下**还没验收完**的工序数（S3.5 第 2 项）：0 = 工序全部已验收。
     */
    int countUnfinishedByTaskId(@Param("taskId") Long taskId);

    /**
     * 某任务在某支线上已完结的工序数（{@code '2'} 验收通过 / {@code '9'} 已作废）。
     * <p>
     * 结单判定用它：预期工序数 = 「任务关联表数 × 支线工序定义数」。
     * 因为一次派发会为每张表各建一套工序，工业化线又是串行逐道派发，
     * 只看「未完结 = 0」会把「只派了前半段」误判为可结单。
     *
     * @param taskId   任务ID
     * @param lineType 支线编码
     * @return 已完结工序数
     */
    int countFinishedByTaskIdAndLine(@Param("taskId") Long taskId,
                                     @Param("lineType") String lineType);

    /** 某任务关联的需求表数（结单判定里算预期工序数的乘数） */
    int countFilesByTaskId(@Param("taskId") Long taskId);

    /**
     * 某任务关联的需求表清单（展示用）。
     * <p>
     * 展示名取最新版本的原始名，与其它列表口径一致。
     *
     * @param taskId 任务ID
     * @return 需求表清单（{@code fileId/fileName/reqCode/auditStatus}）
     */
    java.util.List<Map<String, Object>> selectTaskFiles(@Param("taskId") Long taskId);

    /**
     * 某任务下已完结的工序数（{@code status='2'} 或 {@code '9'}），用于判断任务能否自动结单。
     */
    int countFinishedByTaskId(@Param("taskId") Long taskId);

    /**
     * 清掉任务上的结单痕迹（结单人 / 结单时间 / 实际完成时间）。
     * <p>
     * {@code updateSysDevTask} 是动态 SQL，字段置 null 会被跳过，
     * 所以重开任务时需用它单独清；与临时派单（返工）的重开口径一致。
     *
     * @param taskId   任务ID
     * @param updateBy 操作人账号
     * @return 影响行数
     */
    int clearCloseTrace(@Param("taskId") Long taskId, @Param("updateBy") String updateBy);

    /**
     * 删除重派时清掉该任务下的全部工序（工序表无软删标记）。
     *
     * @param taskId 任务ID
     * @return 删掉的工序行数
     */
    int deleteProcessesByTaskId(@Param("taskId") Long taskId);

    /**
     * 工序全部验收完毕 → 任务直接结单（40）。
     */
    int markTaskClosed(@Param("taskId") Long taskId, @Param("closeBy") String closeBy);

    /**
     * 临时派单（返工）：把已结单的任务重开为进行中（40 → 20），并清掉结单痕迹。
     * <p>
     * 任务上原本记了开发人员的（单工序任务），一并改记为返工后的人；
     * 原本为空的（多工序任务，各自有人）保持为空。
     *
     * @param taskId          任务ID
     * @param updateBy        操作人账号
     * @param devUserId       返工后派给谁
     * @param devUserName     开发人员账号
     * @param devUserNickName 开发人员昵称
     * @return 影响行数；只放行 task_status='40' 的任务
     */
    int reopenTask(@Param("taskId") Long taskId, @Param("updateBy") String updateBy,
                   @Param("devUserId") Long devUserId,
                   @Param("devUserName") String devUserName,
                   @Param("devUserNickName") String devUserNickName);

    /**
     * 我的任务：按工序负责人筛，不是任务负责人。
     *
     * @param processStatus 工序状态（'0' 未开始 / '1' 待验收）；为空则不限
     * @param statusIn      任务状态，逗号多值；为空则不限
     */
    java.util.List<SysDevTask> selectMyTasksByProcess(@Param("userId") Long userId,
            @Param("processStatus") String processStatus,
            @Param("statusIn") String statusIn);

    /** 与 {@link #selectMyTasksByProcess} 同口径的行数，供首页角标 */
    int countMyTasksByProcess(@Param("userId") Long userId,
            @Param("processStatus") String processStatus,
            @Param("statusIn") String statusIn);

  /** 待验收的任务：状态 30 且名下至少有一道工序已验收（各组派发人员的「待我验收」） */
  java.util.List<SysDevTask> selectPendingUpperVerifyTasks(@Param("groupCodes") java.util.List<String> groupCodes);

  /**
   * 「待我验收」页签实际显示的行数（两块表格行数之和：系统线按工序平铺、工业化线按任务成行）。
   */
  int countUpperVerifyRows(@Param("groupCode") String groupCode);

  /**
   * 某来源派发记录名下还没完成的任务数（线关闭判定，暂无调用方，保留作为回滚路径）。
   */
  int countUnfinishedBySourceAssign(@Param("sourceAssignId") String sourceAssignId);

  /**
   * 按「需求 + 支线」找那条线尚未结单的任务。
   *
   * @return 未结单的任务；不存在时返回 null
   */
  SysDevTask selectUnfinishedByFileAndLine(@Param("fileId") String fileId, @Param("lineType") String lineType);

  /**
   * 某个需求表在某个组名下有多少个任务（按「文件 + 组」统计，经中间表覆盖该文件的所有任务）。
   */
  int countTaskByFileAndGroup(@Param("fileId") String fileId, @Param("groupCode") String groupCode);

  /**
   * 某个需求表在某个组名下未结单的任务数（与 {@link #countTaskByFileAndGroup} 配对）。
   */
  int countUnfinishedTaskByFileAndGroup(@Param("fileId") String fileId, @Param("groupCode") String groupCode);

  /**
   * 设置任务休眠状态。flag 为 '1' 时写休眠人与时间，否则清空休眠人。
   *
   * @param taskId 任务 ID
   * @param flag   休眠标记：'1' 休眠中，其余恢复
   * @param operBy 操作人
   * @return 更新行数
   */
  int updateSleepState(@Param("taskId") Long taskId, @Param("flag") String flag,
                       @Param("operBy") String operBy);

  /**
   * 休眠中的工业化任务：待重启页列表。
   *
   * @param keyword 按需求表名 / 工业化编号 / 模块型号模糊匹配；空则不过滤
   * @return 任务行，带 chip_model / data_type / industrial_code
   */
  java.util.List<SysDevTask> selectSleepingTasks(@Param("keyword") String keyword);
}
