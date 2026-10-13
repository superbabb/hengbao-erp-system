package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysDevTask;

import java.util.Date;
import java.util.List;

/**
 * 开发任务台账 Service（第三阶段 S2，2026-09-22）。
 *
 * <p>流程：建任务（待派发）→ 派给开发人员（进行中）→ 开发人员接受 →
 * 提交完成（待结单）→ 组长确认关闭（已结单）。
 *
 * @author ruoyi
 */
public interface ISysDevTaskService
{
    /** 列表（带筛选与排序；排序口径：期望完成时间升序、空值最后） */
    List<SysDevTask> selectSysDevTaskList(SysDevTask query);

    /** 按主键查询 */
    SysDevTask selectSysDevTaskById(Long taskId);

    /**
     * 新增任务。
     * <p>
     * 任务编号：用户填了就用用户的（立项书不存在时手工填的场景），
     * **没填则按分类自动生成**（箱盒贴 → QS，其余 → DS；按天递增）。
     * 状态默认「10 待派发」。
     */
    AjaxResult insertSysDevTask(SysDevTask task);

    /** 修改任务（只更新非空字段） */
    AjaxResult updateSysDevTask(SysDevTask task);

    /** 删除任务（软删：置 del_flag） */
    AjaxResult deleteSysDevTaskById(Long taskId);

    /**
     * S11（2026-09-22）：工业化组「删除重派」—— 清掉该任务下的工序并软删任务，
     * 让这条支线回到「待派发」。
     */
    AjaxResult deleteAndRedispatch(String fileId, String lineType);

    /**
     * 预览下一个任务编号 —— 前端选完分类后调它，把编号显示在表单里。
     * <p>
     * 纯预演：**不占用号**。真正取号在新增时，撞号由唯一索引兜底并自动重试。
     *
     * @param category 分类编码（COMM / SOCIAL / FINANCE / BOXLABEL / OTHER）；可空
     * @param lineType 支线编码；工业化线一律 {@code IN} 前缀，其余按分类 {@code QS} / {@code DS}
     * @return 形如 {@code DS260922-01}
     */
    String previewNextTaskNo(String category, String lineType);

    /**
     * 派发：把任务指派给开发人员（10 待派发 → 20 进行中）。
     *
     * @param taskId           任务ID
     * @param developUserId    开发人员
     * @param expectFinishTime 期望完成时间（可空；填了会覆盖原值）
     * @param remark           派发说明（可空）
     */
    AjaxResult assignTask(Long taskId, Long developUserId, Date expectFinishTime, String remark);

    /** 接受任务：开发人员确认接手（记 accept_time；状态保持 20 进行中） */
    AjaxResult acceptTask(Long taskId);

    /**
     * 提交完成：开发人员上传成果并标记完成（20 进行中 → 30 待结单）。
     * <p>
     * {@code real_finish_time} 记的是**这次提交的时间** ——
     * 组长之后关闭时，"任务完成时间"取的就是它。
     */
    AjaxResult finishTask(Long taskId, String attachPath, String attachName, String submitRemark);

    /**
     * 关闭 / 完成任务（→ 40 已结单），记 close_by / close_time。
     * <p>
     * 2026-09-29：去掉开发组层后，执行人由各组派发人员接手。三种模式：
     * <ul>
     *   <li>{@code finishAll = true} —— **完成**：未完结的工序一并置为「已完成」(2)，再关任务；</li>
     *   <li>{@code force = true} —— **强行关闭**：未完结的工序一并置为「已作废」(9)，再关任务；</li>
     *   <li>两者都不传 —— 普通关闭，仍要求任务处于 30 待结单（工序已全部验收完）。</li>
     * </ul>
     * 两种强制模式都会在需求时间线上留一条记录，说明哪些工序被一并处理了。
     */
    AjaxResult closeTask(Long taskId, String remark, boolean force, boolean finishAll);

    /**
     * 一级验收（底层派发人员）：只记验收人与时间，**不单独占状态**。
     * <p>
     * 通过后任务仍是 30 待结单，等组长关闭；驳回则退回 20 进行中，
     * 开发人员可重新提交。
     */
   AjaxResult verifyTask(Long taskId, boolean pass, String remark);

  /**
   * 可选开发人员（派发时的下拉）。
   * <p>
   * 取系统组成员角色 {@code system} 下的启用用户。
   * 不走 {@code FileAssignMapper.selectUsersByRoleKey} 那个 ——
   * 它的权限挂在 {@code assign:staff} 上，而做任务的是 {@code dev:task:*} 这一组人。
   *
   * @return 用户列表（仅 userId / userName / nickName）
   */
  java.util.List<com.ruoyi.common.core.domain.entity.SysUser> listDevelopUsers();

  /**
   * 取任务详情（下载附件时要用，需拿到 attachPath）。
   * <p>
   * 与 {@code selectSysDevTaskById} 是同一个查询，只是给下载接口一个语义清楚的名字。
   *
   * @param taskId 任务ID
   * @return 任务；不存在返回 null
   */
  SysDevTask getForDownload(Long taskId);

  /* ================= S3.5：派发层 → 任务 ================= */

  /**
   * **按工序派人并建任务**（S3.5 的核心）。
   * <p>
   * 「待派发」页展开一个需求的工序清单，逐道工序选人后调它 ——
   * **每道工序建一个任务**，同时生成对应的工序记录（挂 `task_id`）。
   * <p>
   * 一道工序只能派一次：已建过任务的工序会被挡下（靠
   * {@code selectAllProcessCodes} 判定）。
   *
   * @param fileId      需求ID
   * @param assignId    来源派发记录（组级那条，用作 {@code source_assign_id} 幂等判据）
   * @param lineType    支线（system / industrial_dev / industrial_test）
   * @param projectType 项目类型 A/B/C/D（2026-09-30；**系统线必填**，工业化线不填）
   * @param category    分类 COMM/SOCIAL/FINANCE/BOXLABEL/OTHER（2026-09-30；系统线必填，
   *                    并决定任务编号前缀：箱盒贴 QS、其余 DS）
   * @param orderNo     施工单号（2026-09-30；**可选**，手工录入，目前不做校验，原样存进 order_no）
   * @param projectName 项目名称（C-b / 2026-10-13；**仅系统线传**，可选 ——
   *                    非空时写入需求表并快照到任务；其他线传 null，行为与改动前一致）
   * @param projectId   选中的已有项目 ID（C-b；可选 —— 传了就归入该项目，
   *                    没传但有名称则新建；允许重名，不拦截）
   * @param fileIds     **一组**需求表 ID（C-d / 2026-10-13；可选）——
   *                    系统线一次派发项目下多张表时传入，它们共用同一个任务编号；
   *                    不传 / 单元素时行为与改动前完全一致（其他线恒如此）。
   *                    列表第一个视为主文件（承载 source_file_id 与工序的 file_id）。
   * @param items       每项 {@code {processCode, devUserId, expectFinishTime}}
   * @param remark      派发说明（可选）
   * @return 结果
   */
  AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
                           String projectType, String category, String orderNo,
                           String projectName, String projectId,
                           java.util.List<String> fileIds,
                           java.util.List<java.util.Map<String, Object>> items, String remark);

  /**
   * 某支线的**工序定义清单**（带「已派 / 可派」标记，2026-09-30）。
   * <p>
   * 弹窗据此只显示「现在能派的那一道」—— 工序是串行的，
   * 前序没完成就派不了下一道。传入 {@code fileId} 才能算；为空时两个标记全 false。
   *
   * @param fileId   需求ID（可空）
   * @param lineType 支线编码
   * @return 每项 {@code {processCode, processName, needAttach, dispatched, finished, dispatchable}}
   *         （{@code finished} 是 2026-09-30 加的：已完结的工序前端显示「已完成」而非「已派」）
   */
  java.util.List<java.util.Map<String, Object>> listProcessDefs(String fileId, String lineType);

  /**
   * **管理员专用**：全部任务 + 每个任务的工序 + 全部数据组工序（2026-09-30）。
   * <p>
   * ⚠ 按用户要求这条**不建权限标识**（不占 sys_menu 的 perms），
   * 所以卡口在实现里 —— 非管理员返回 {@code null}，由 Controller 报错。
   *
   * @return {@code {tasks: [...], dataProcesses: [...]}}；非管理员返回 null
   */
  java.util.Map<String, Object> listAllForAdmin();

  /**
   * **待派发**列表：已派到本组、但还没建过任何任务的需求。
   *
   * @param groupCode 组编码（system / industrial）；为空时按当前用户管辖的组推
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> listPendingDispatch(String groupCode);

  /**
   * **待二级验收**的任务（开发组派发组长的「待我验收」）：
   * 状态 30 且名下工序全部已完成。
   */
  java.util.List<SysDevTask> listPendingUpperVerify();

  /**
   * 临时派单的可选需求（S3.5 / 2026-09-22）：已归档、未删除，按关键词模糊搜。
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword);

  /**
   * 工序级换人（S3.5 第 2 项）：只换这一道工序的开发人员，同任务其它工序不动。
   */
  AjaxResult reassignProcess(String processId, Long devUserId, String remark);

  /**
   * 我的任务（S3.5 第 2 项）：按**工序负责人**筛，每个任务带上工序清单。
   *
   * @param tab '0' 待完成 / '1' 待验收 / '2' 已完成 / 其它 全部
   */
  java.util.List<SysDevTask> listMyDevTasks(String tab);

  /**
   * 更新**执行备注**（开发人员随时可写，工业化组第 4 条要求）。
   *
   * @param taskId 任务ID
   * @param remark 备注内容
   */
  AjaxResult updateWorkerRemark(Long taskId, String remark);
}
