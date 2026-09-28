package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.vo.DevAssignVo;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.domain.vo.ReqReportVo;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 需求派发服务
 * <p>
 * 承载**三层派发**（V1.6）：
 *
 * <pre>
 *   第 1 层  审核 → 数据组 / 开发组              {@link #assignToGroups}
 *   第 2 层  开发组派发组长 → 系统组 / 工业化组     {@link #assignToSubGroups}
 *   第 3 层  各组派发人员 → 具体开发者            {@link #assignToStaff}
 * </pre>
 *
 * <p>流程原文（{@code doc/新建 文本文档.txt}）：审核（E2）派向
 * {@code F1 数据组用户} 或 {@code G1 开发组用户}；开发组（G2）再派向
 * {@code H1 系统组} 或 {@code I1 工业化组}；最后各组派发人员派人到具体开发者。
 *
 * <p>主线状态变化：40 已归档 → 50 开发中，经
 * {@code IFileReqFlowService.changeStatus} 完成，自动写流转日志。
 * 该流转只由第 1 层触发，第 2、3 层要求已是 50。
 *
 * <p>权限：第 1 层 {@code system:file:assign:group}（审核）、
 * 第 2 层 {@code system:file:assign:team}（{@code dev_leader}）、
 * 第 3 层 {@code system:file:assign:staff}（各子组派发人员）。
 *
 * @author ruoyi
 */
public interface IFileAssignService
{
    /**
     * **第 1 层**：审核派发到组（40 已归档 → 50 开发中）——可一次多选。
     * <p>
     * V1.6：去向限**顶层两个组** —— {@code data}（数据组）/ {@code develop}（开发组）。
     * 审核不再直接派到系统组 / 工业化组，那一层由开发组派发组长决定
     * （见 {@link #assignToSubGroups}）。
     * <p>
     * 同一需求的**同一个组、同一个版本**不允许重复派发。
     *
     * @param fileId     需求ID
     * @param groupCodes 组编码列表：{@code data} / {@code develop}
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark);

    /**
     * **第 2 层**：开发组派发组长分派到**下辖组**（{@code dev_leader}）。
     * <p>
     * 前提：该需求已由审核派发到「开发组」，且主线状态为 50 开发中。
     * 去向限开发组的下辖组：{@code system}（系统组）/ {@code industrial}（工业化组）。
     * <p>
     * ⚠ 这一层是 V1.6 恢复的 —— 它对应流程原文的 {@code G1 开发组用户 → G2 → H1/I1}。
     * V1.4 曾把它略去，于是审核直接打到了系统组 / 工业化组。
     * <p>
     * 同一需求的**同一个组、同一个版本**不允许重复派发。
     *
     * @param fileId     需求ID
     * @param groupCodes 子组编码列表：{@code system} / {@code industrial}
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToSubGroups(String fileId, List<String> groupCodes, String remark);

    /**
     * 「开发组派发」页：列出已派到某组、主线仍在开发中的待办。
     * <p>
     * 返回行里带 {@code assignedGroups}（已往下派到哪些子组），
     * 页面靠它把已派完的行置灰、避免重复派发。
     * <p>
     * 只有**有下辖组**的组才有这个清单（即开发组）；数据组直接派人，没有这一层。
     * 无权限（非本组派发人员且非管理员）或组不合法时返回空集合。
     *
     * @param groupCode 组编码（第 2 层传 {@code develop}）
     * @return 待分派列表
     */
    List<DevAssignVo> listPendingSubAssigns(String groupCode);

    /**
     * 组派发人员派人（写人员级派发 + 生成该支线全部过程记录）
     * <p>
     * 前提：该需求已由审核派发到组，且主线状态为 50 开发中。
     * <p>
     * 2026-09-19 改：支持**一次派多条支线、且各支线可以派给不同的人**。
     * 工业化组的派发人员因此可以一次把「开发」「测试」两条线分别派给两个人。
     * 两个列表**按下标一一对应**，长度必须一致。
     *
     * @param fileId     需求ID
     * @param lineTypes  支线编码列表：{@code system} / {@code data} /
     *                   {@code industrial_dev} / {@code industrial_test}
     * @param devUserIds 开发人员ID列表，与 lineTypes 下标对应
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToStaff(String fileId, List<String> lineTypes, List<Long> devUserIds, String remark);

    /**
     * 按**组**查询可派发的开发人员
     * <p>
     * <b>后端过滤</b>：只返回持有该组角色标记（{@code system} / {@code data} /
     * {@code industrial}）且启用、未删除的用户，不依赖前端筛选。
     * 派发人员只能看到本人所属组的开发人员；管理员不受限。
     *
     * @param groupCode 组编码：{@code system} / {@code data} / {@code industrial}
     * @return 开发人员列表（仅含 userId / userName / nickName）；无权限或组不合法时返回空集合
     */
    List<SysUser> listDevUsers(String groupCode);

    /**
     * 查询某需求的过程记录（按线路、序号排序）
     *
     * @param fileId 需求ID
     * @return 过程记录集合
     */
    List<FileDevProcess> listProcesses(String fileId);

    /**
     * 查询某需求的全部派发记录（按派发时间倒序）
     *
     * @param fileId 需求ID
     * @return 派发记录集合
     */
    List<FileAssign> listByFileId(String fileId);

    /**
     * 「我的任务」：当前登录用户的过程清单（含需求展示信息）。
     *
     * @param status 过程状态筛选（0 未开始 / 1 待验收 / 2 已完成）；为空则全部
     * @return 任务行
     */
    List<MyTaskVo> listMyTasks(String status);

    /**
     * 开发人员标记过程完成（提交验收）。
     * <p>
     * 只能完成派给本人的过程；需附件的过程必须先传附件。
     * 完成后状态为「待验收」（1），**不代表流程结束** —— 还要派发人员验收。
     *
     * @param processId  过程ID
     * @param attachFile 附件（过程要求附件时必传）
     * @param remark     开发说明（可选）
     * @return 结果
     */
    AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark);

    /**
     * 派发人员验收过程（T27，2026-09-19 本次一并实现）。
     * <p>
     * 开发人员提交完成后过程处于「待验收」(1)，**不代表流程结束** ——
     * 还要派发人员点确定。验收通过置「已完成」(2)并带验收信息；
     * 不通过则退回「未开始」(0)，开发人员可重新提交。
     * <p>
     * 只有该需求所属组的派发人员（或管理员）能验收。
     * 全部支线的过程都到「已完成」(2) 时，主线由 50 流转到 60。
     *
     * @param processId 过程ID
     * @param pass      是否通过
     * @param remark    验收意见（可选）
     * @return 结果
     */
    AjaxResult verifyProcess(String processId, boolean pass, String remark);

    /**
     * 组长退回工序（2026-09-28）。
     * <p>
     * 与 {@link #verifyProcess} 分开，因为**权限角色不同**：
     * 那个校验「该支线所属组的派发人员」，这个校验「开发组派发组长」。
     * 两者混用会把一级验收的权限边界改完。
     * <p>
     * 一次只退一道工序 —— 组长的实际做法是打包下载逐个看，
     * 看到哪道不对退哪道，不需要批量。
     *
     * @param processId 工序ID
     * @param remark    退回意见（可选）
     * @return 结果
     */
    AjaxResult rejectProcessByLeader(String processId, String remark);

    /**
     * 某任务下的全部工序（2026-09-28）。
     * <p>
     * 给「组长打包下载该任务附件」用 —— 与 {@code listProcesses(fileId)}
     * 的区别是按**任务**而不是按需求：一个需求可能同时派给多条线，
     * 组长只该拿到自己这条任务的附件。
     *
     * @param taskId 任务ID
     * @return 工序列表（无工序时返回空表，不返回 null）
     */
    java.util.List<com.ruoyi.file.domain.FileDevProcess> listProcessesByTask(Long taskId);

    /**
     * **上级验收**：开发组派发组长验收整条线（T27）。
     * <p>
     * 验收是两级：
     * <ol>
     *     <li>组派发人员验收**过程**（{@link #verifyProcess}）；</li>
     *     <li>该线过程全部验收完毕后，到**开发组派发组长**这里验收**整条线**（本方法）。</li>
     * </ol>
     * 之后若所有已派的组都已做完，需求自动 50 → 60。
     * <p>
     * ⚠ 只有**子组**（系统组 / 工业化组）的线需要上级验收；
     * 数据组是顶层组、没有上级，过程验收完即这条线完成。
     *
     * @param assignId 人员级派发记录ID（一条线）
     * @param pass     是否通过（当前仅支持通过；线级驳回属于返工 T25）
     * @param remark   验收意见（可选）
     * @return 结果
     */
    AjaxResult verifyAssign(String assignId, boolean pass, String remark);

    /**
     * 「我的任务」页的**派发人员待办**（T27，2026-09-20 扩充）。
     * <p>
     * 按当前登录用户实际持有的派发人员角色，返回四类东西：
     * <ul>
     *     <li>{@code pendingAssign} —— 叶子组派发人员：**待派人**
     *         （本组已派到、还没派人）；</li>
     *     <li>{@code processes} —— 叶子组派发人员：待验收的**过程**；</li>
     *     <li>{@code pendingSubAssign} —— 开发组派发组长：**待分派**
     *         （审核已派到开发组、未分到子组）；</li>
     *     <li>{@code lines} —— 开发组派发组长：待验收的**整条线**。</li>
     * </ul>
     * 派发人员的全部操作因此都在「我的任务」页完成，不必再进需求中心。
     *
     * @return {@code {pendingAssign: [], pendingSubAssign: [], processes: [], lines: []}}
     */
    Map<String, Object> listMyDispatcherTasks();

    /**
     * **T13 更换开发人员**（2026-09-21）。
     * <p>
     * 底层派发人员（系统组 / 工业化组的 {@code *_leader}）派错了人、
     * 或那个人临时不在时，把这条线换成另一个开发者 —— 用来处理
     * 「需要更换开发人员」的情况。
     *
     * <p><b>换法</b>：这条线的人员**原地替换**，不删除记录、不新建记录。
     * 过程记录挂在 {@code assign_id} 上，删掉派发记录会让过程变孤儿、
     * 也会丢掉已经做过的工作。具体地：
     * <ul>
     *     <li>未开始（0）的过程 → 改派给新人；</li>
     *     <li>已提交（1）/ 已完成（2）的过程 → **保持原样**，仍记在旧人名下；</li>
     *     <li>整件事写一条 {@code reassign_staff} 业务日志，需求时间线可见。</li>
     * </ul>
     *
     * <p><b>不允许换的情形</b>：该线已被上级验收、主线不在 50 开发中、
     * 该线已没有未开始的过程（全部提交或完成）、新人不是本组成员。
     *
     * @param assignId     人员级派发记录ID（一条线）
     * @param newDevUserId 新开发人员ID
     * @param remark       更换说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reassignStaff(String assignId, Long newDevUserId, String remark);

    /**
     * **T25 临时派单（返工）**（2026-09-21）。
     * <p>
     * 用在「一条线已经跑完、但需要重做」的场合：线级验收发现问题、
     * 或需求已全部完成（60）后又要重开某条线。
     *
     * <p><b>只适用于开发组线</b>（系统组 / 工业化组）—— 数据组线是自助式的，
     * 派到组即开工、完成即结束，没有返工机制。
     *
     * <p><b>做法</b>（历史不删）：
     * <ol>
     *     <li>新建一条 {@code assign_level='rework'} 记录（带 {@code temp_assign_id} 批次号），
     *         原记录原样保留 —— 界面看得出这条线此前跑过一轮；</li>
     *     <li>按返工点复制过程：**返工点之前**的过程直接算已完成（连同附件与说明继承），
     *         **返工点及之后**的归零重做；</li>
     *     <li>主线 60 已完成 → 50 开发中（走 {@code ReqActionEnum.REWORK}）；
     *         若本来就还在 50（线级返工），则不流转；</li>
     *     <li>写一条 {@code rework} 业务日志，需求时间线可见。</li>
     * </ol>
     *
     * @param assignId      要返工的线（人员级 / 返工级记录ID）
     * @param fromProcessId 返工点（从哪个过程开始重做）；为空则从第一个过程开始
     * @param newDevUserId  返工后派给谁；为空则仍派给原来那个人
     * @param remark        返工说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reworkLine(String assignId, String fromProcessId, Long newDevUserId, String remark);

    /**
     * **T26 报告汇总视图**（2026-09-21）。
     * <p>
     * 把一个需求下**所有线**的过程与附件汇总成一个视图：
     * 三条线（数据组 / 系统组 / 工业化线的开发与测试支线）+ 返工开出来的线。
     * 原先这些附件分散在各条线的过程记录里，验收时得逐个点开看。
     *
     * @param fileId 需求ID
     * @return 汇总视图；需求不存在时返回 null
     */
    ReqReportVo getReqReport(String fileId);

    /**
     * T26：按过程ID取一条过程记录（下载该过程附件时要用）。
     *
     * @param processId 过程ID
     * @return 过程记录；不存在返回 null
     */
    FileDevProcess getProcessById(String processId);

    /**
     * S10（2026-09-23）：数据组线的「待收取 / 已收取」。
     * <p>
     * 数据组不建台账（方案 §三），这两张列表完全由工序状态推导：
     * {@code line_type='data'} 的工序，{@code status='2'} 视为已收取，其余为待收取。
     *
     * @param done '1' 只看已收取；'0' 只看待收取
     * @return 需求行（Map，字段为驼峰别名）
     */
    java.util.List<java.util.Map<String, Object>> listDataGroupLines(String done);
}
