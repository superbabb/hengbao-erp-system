package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.vo.ComboAssignVo;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.domain.vo.ReqReportVo;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 需求派发服务（派发到组、逐工序派人、验收与收口）。
 *
 * @author ruoyi
 */
public interface IFileAssignService
{
    /**
     * 审核派发到组（40 已归档 → 50 开发中），可一次多选。
     * <p>
     * 同一需求的同一个组、同一个版本不允许重复派发。
     *
     * @param fileId     需求ID
     * @param groupCodes 组编码列表：{@code data} / {@code system} / {@code industrial}
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark,
                             List<String> requirementList);

    /**
     * 按组合派发到组：组合内全部成员表一次性派给同一组。
     *
     * @param comboId   组合 ID
     * @param groupCode 目标组编码
     * @param remark    派发说明（可空）
     * @return 结果；有成员表无法派发时列出全部原因
     */
    AjaxResult assignComboToGroup(String comboId, String groupCode, String remark);

    /**
     * 待派发页勾选组合后一次派到多个组。
     * <p>
     * 工业化组派组合本身；系统组 / 数据组按成员表逐张派，
     * 已派过或因状态不可派的表静默跳过。
     *
     * @param comboId    组合 ID
     * @param groupCodes 派发去向（可多选）
     * @param remark     派发说明
     * @return 结果
     */
    AjaxResult assignComboWithGroups(String comboId, List<String> groupCodes, String remark);

    /**
     * 我派发的组合（已派发 / 已完成），带主成员名与任务进展。
     *
     * @param keyword 组合内需求表名片段，可为空
     * @return 组合派发记录
     */
    List<ComboAssignVo> listMyAssignedCombos(String keyword);

    /**
     * 某张需求表所属的已派发组合，供时间线使用。
     *
     * @param fileId 需求表 ID
     * @return 组合派发记录
     */
    List<ComboAssignVo> listCombosOfFile(String fileId);

    /**
     * 按组查询可派发的开发人员（只含该组角色且启用、未删除的用户）。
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
     * 开发人员标记过程完成（提交验收，状态置「待验收」）；需附件的过程必须先传附件。
     *
     * @param processId  过程ID
     * @param attachFile 附件（过程要求附件时必传）
     * @param remark     开发说明（可选）
     * @param packageName 包名（组包工序必填）
     * @param svnUrls    开发填写的 SVN 地址，一行一条；空白项忽略
     * @param industrialCode 工业化编号（组包工序必填）
     * @return 结果
     */
    AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark,
                               String packageName, java.util.List<String> svnUrls,
                               String industrialCode);

    /**
     * 派发人员验收过程：通过置「已完成」(2) 并记录验收信息，不通过退回「未开始」(0)。
     * <p>
     * 仅该需求所属组的派发人员（或管理员）可操作；全部工序完成后主线由 50 流转到 60。
     *
     * @param processId 过程ID
     * @param pass      是否通过
     * @param remark    验收意见（可选）
     * @return 结果
     */
    AjaxResult verifyProcess(String processId, boolean pass, String remark);

    /**
     * 需求收口：所有已派的组都完成 → 需求 50 → 60。
     * <p>
     * 判定前先锁需求行，把并发的收口请求串行化。
     *
     * @param fileId 需求ID
     * @param remark 流转说明（写进时间线）
     * @return 已收口返回成功结果；未满足完成条件返回 {@code null}
     */
    AjaxResult tryFinish(String fileId, String remark);

    /**
     * 重算任务能否结单（供编辑任务增减表后调用）。
     * <p>
     * 结单判定依赖「关联表数 × 支线工序数」，增减表后必须重跑一次，
     * 否则任务状态与实际不符。幂等。
     *
     * @param taskId 任务ID
     */
    void recalcTaskClose(Long taskId);

    /**
     * 某任务下的全部工序，供组长打包下载该任务附件用。
     *
     * @param taskId 任务ID
     * @return 工序列表（无工序时返回空表，不返回 null）
     */
    java.util.List<com.ruoyi.file.domain.FileDevProcess> listProcessesByTask(Long taskId);

    /**
     * 「我的任务」页的派发人员待办（按当前登录用户实际持有的派发人员角色返回）。
     *
     * @return {@code {pendingAssign: [], pendingSubAssign: [], processes: [], lines: []}}
     */
    Map<String, Object> listMyDispatcherTasks();

    /**
     * 更换开发人员：把一条线的人员原地替换给新开发者，不删除、不新建记录。
     * <p>
     * 未开始(0) 的工序改派给新人；已提交(1) / 已完成(2) 的工序保持原样。
     *
     * @param assignId     人员级派发记录ID（一条线）
     * @param newDevUserId 新开发人员ID
     * @param remark       更换说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reassignStaff(String assignId, Long newDevUserId, String remark);

    /**
     * 临时派单（返工）：线级验收发现问题或需求已完成(60) 后重开某条线（仅开发组线）。
     * <p>
     * 新建一条 {@code assign_level='rework'} 记录并保留原记录；返工点之前的过程算已完成，
     * 返工点及之后的过程归零重做。
     *
     * @param assignId      要返工的线（人员级 / 返工级记录ID）
     * @param fromProcessId 返工点（从哪个过程开始重做）；为空则从第一个过程开始
     * @param newDevUserId  返工后派给谁；为空则仍派给原来那个人
     * @param remark        返工说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reworkLine(String assignId, String fromProcessId, Long newDevUserId, String remark);

    /**
     * 临时派单（返工·任务级）：把一个已结单的任务整体重开。
     * <p>
     * 返工以任务为单位：任务覆盖的每张需求表一起重开 —— 从指定工序起（含）
     * 的工序就地归零并改派，任务回到进行中，已完成的需求表退回开发中。
     *
     * @param taskId          要返工的任务
     * @param fromProcessCode 返工点（从哪道工序开始重做）；为空则从第一道工序开始
     * @param newDevUserId    返工后派给谁；为空则沿用任务原开发人员
     * @param remark          返工说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reworkTask(Long taskId, String fromProcessCode, Long newDevUserId, String remark);

    /**
     * 工业化组逐工序返工：从指定工序起重做，不必等整个任务跑完。
     * <p>
     * 与 {@link #reworkTask} 的区别：
     * <ul>
     *   <li>任务状态不限已结单，进行中 / 待结单也可以；</li>
     *   <li>不强制重开任务 —— 任务还在跑就保持原状态，避免把「一道工序不合格」
     *       放大成「整个任务重开」；</li>
     *   <li>返工点必须是已完成的工序（{@code status='2'}），
     *       未开始的工序没得返。</li>
     * </ul>
     *
     * @param taskId      任务 ID
     * @param processCode 返工点工序编码（必填）
     * @param newDevUserId 返工后派给谁；为空则沿用任务原开发人员
     * @param remark      返工说明（可选，记入时间线）
     * @return 结果
     */
    AjaxResult reworkIndustrialProcess(Long taskId, String processCode, Long newDevUserId, String remark);

    /**
     * 报告汇总视图：把一个需求下所有线的过程与附件汇总成一个视图。
     *
     * @param fileId 需求ID
     * @return 汇总视图；需求不存在时返回 null
     */
    /**
     * 报告汇总：{@code taskId} 为空时汇总整个需求的全部线，非空时只汇总该任务。
     *
     * @param fileId 需求ID
     * @param taskId 任务ID；为空表示按需求汇总
     * @return 汇总结果；需求不存在时返回 null
     */
    ReqReportVo getReqReport(String fileId, String taskId);

    /**
     * 按过程ID取一条过程记录（下载该过程附件时用）。
     *
     * @param processId 过程ID
     * @return 过程记录；不存在返回 null
     */
    FileDevProcess getProcessById(String processId);

    /**
     * 按原工序ID取一条<b>已归档</b>的历史记录。
     * <p>
     * 返工不再就地归零，而是把旧行整行搬进 {@code sys_file_dev_process_hist}，
     * 主表删除。附件下载接口在主表查不到时回落这里 —— 返工不删磁盘文件，
     * 上一轮的附件仍可下载。
     *
     * @param processId 原工序ID
     * @return 历史行；不存在返回 null
     */
    com.ruoyi.file.domain.FileDevProcessHist getArchivedProcessById(String processId);

    /**
     * 某任务的全部历史工序（返工前各轮），按轮次与序号排序。
     *
     * @param taskId 任务ID
     * @return 历史行；从未返工返回空列表
     */
    java.util.List<com.ruoyi.file.domain.FileDevProcessHist> listProcessHistory(Long taskId);

    /**
     * 数据组线的「待收取 / 已收取」列表，由工序状态推导
     * （{@code line_type='data'} 的工序，{@code status='2'} 视为已收取）。
     *
     * @param done '1' 只看已收取；'0' 只看待收取
     * @return 需求行（Map，字段为驼峰别名）
     */
    java.util.List<java.util.Map<String, Object>> listDataGroupLines(String done);

    /**
     * 关闭派发：派发人员判定该需求表不需要派到本组，把本次组级派发作废。
     * <p>
     * 只打标记不删记录，因此可以追溯谁在何时以何原因关闭。
     * 关闭后：
     * <ul>
     *   <li>该记录不再出现在「待分派」；</li>
     *   <li>不再阻挡审核重新派发到本组；</li>
     *   <li>若该需求表已无其他未关闭的组级派发，状态从 50 退回 40 已归档。</li>
     * </ul>
     * 已有任务的不允许关闭（工作已开始，应走结单或作废）。
     *
     * @param assignId 组级派发记录 ID；系统组按项目展开
     * @param remark   关闭原因（可空）
     * @return 结果
     */
    AjaxResult closePendingDispatch(String assignId, String remark);

    /**
     * 终止本线：「这条线到此为止」的统一入口，按有无工序自动分流。
     * <p>
     * 派发人员只做一个判断 —— 本组还要不要继续做这条线。系统按现状选路径：
     * <ul>
     *   <li><b>该表在本组尚未建任务</b>（没有任何工序）：等价于关闭派发，
     *       组级记录打 close_flag，需求无其他在做组时退回 40 已归档；</li>
     *   <li><b>该表在本组已有任务</b>：把任务里尚未派出的工序补建为
     *       「不适用」（status = '9'），计入结单判定，任务随即 20 → 40，
     *       需求在所有组都完成时收口为 60。</li>
     * </ul>
     * 两条路径都不删除任何记录，工序痕迹与操作日志全部保留。
     *
     * @param assignId 组级派发记录 ID；系统组按项目展开
     * @param lineType 支线编码；该表在本组已有任务时必填（工业化组有开发 / 测试两条线）
     * @param remark   终止原因（可空）
     * @return 结果
     */
    AjaxResult terminateLine(String assignId, String lineType, String remark);
}
