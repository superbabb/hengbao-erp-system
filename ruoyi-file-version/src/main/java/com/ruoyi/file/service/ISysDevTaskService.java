package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysDevTask;

import java.util.List;

/**
 * 开发任务台账 Service。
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
     * 工业化组「删除重派」：清掉该任务下的工序并软删任务，使这条支线回到「待派发」。
     */
    AjaxResult deleteAndRedispatch(String fileId, String lineType);

    /**
     * 预览下一个任务编号（不占用号，真正取号在新增时）。
     *
     * @param category 分类编码（COMM / SOCIAL / FINANCE / BOXLABEL / OTHER）；可空
     * @param lineType 支线编码；工业化线一律 {@code IN} 前缀，其余按分类 {@code QS} / {@code DS}
     * @return 形如 {@code DS260922-01}
     */
    String previewNextTaskNo(String category, String lineType);

  /**
   * 取任务详情（下载附件时用，需拿到 attachPath）。
   *
   * @param taskId 任务ID
   * @return 任务；不存在返回 null
   */
  SysDevTask getForDownload(Long taskId);

  /* ================= 派发层 → 任务 ================= */

  /**
   * 按工序派人并建任务：每道工序建一个任务，同时生成对应的工序记录（挂 {@code task_id}）。
   * <p>
   * 一道工序只能派一次，已建过任务的工序会被挡下。
   *
   * @param fileId      需求ID
   * @param assignId    来源派发记录（组级那条，用作 {@code source_assign_id} 幂等判据）
   * @param lineType    支线（system / industrial_dev）
   * @param projectType 项目类型 A/B/C/D（系统线必填，工业化线不填）
   * @param category    分类 COMM/SOCIAL/FINANCE/BOXLABEL/OTHER（系统线必填，
   *                    并决定任务编号前缀：箱盒贴 QS、其余 DS）
   * @param orderNo     施工单号（可选，原样存进 order_no）
   * @param projectName 项目名称（仅系统线传，可选 —— 非空时按名合并到已有项目或新建，并快照到任务）
   * @param fileIds     一组需求表 ID（可选）—— 系统线一次派发项目下多张表时传入，
   *                    它们共用同一个任务编号；列表第一个视为主文件
   * @param items       每项 {@code {processCode, devUserId, expectFinishTime}}
   * @param remark      派发说明（可选）
   * @param requirements 开发需求列表（无需求表建任务、或临时派单补写时由派发人员填写；null 表示不修改）
   * @param taskId      无需求表补派的目构任务 ID；有表任务传 null
   * @param comboId     所属组合 ID（工业化组按组合派发时传）；非空时任务防重按组合，不按表
   * @param paramId     工业化单 ID；非空时任务与单绑定，末端工序按单的数据类型定
   * @return 结果
   */
  AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
                           String projectType, String category, String orderNo,
                           String projectName,
                           java.util.List<String> fileIds,
                           java.util.List<java.util.Map<String, Object>> items, String remark,
                           java.util.List<String> requirements, Long taskId, String comboId,
                           String paramId);

  /**
   * 某支线的工序定义清单（带「已派 / 可派」标记）。
   * <p>
   * 工序串行：前序没完成就派不了下一道；传入 {@code fileId} 才能算。
   *
   * @param fileId   需求ID（可空）
   * @param lineType 支线编码
   * @param taskId   无需求表补派时的目构任务 ID；有表任务传 null
   * @return 每项 {@code {processCode, processName, needAttach, dispatched, finished, dispatchable}}
   */
  java.util.List<java.util.Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId);

  /**
   * 某条线的工序定义清单（组合维度）。
   * <p>
   * comboId 非空时只认本组合的任务，不按表查 —— 同一张表可同属多个组合。
   */
  java.util.List<java.util.Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
                                                                String comboId);

  /**
   * 某条线的工序定义清单（派发记录维度）。
   * <p>
   * assignId 非空时按该派发记录定位任务，不按表查：
   * 工业化组同一张表可能有新旧版本并行，各版本必须看各自的工序。
   *
   * @param assignId 组级派发记录 ID（可空）
   */
  java.util.List<java.util.Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
                                                                String comboId, String assignId, String paramId);

  /**
   * 开发需求列表预填。
   * <p>
   * 优先级：任务级 → 表级 → 项目级兼底。
   *
   * @param fileId   需求表 ID
   * @param lineType 支线编码（可空）
   * @return 需求描述列表，按序号排列；没有则空列表
   */
  java.util.List<String> listRequirementPrefill(String fileId, String lineType);

  /**
   * 同 {@link #listRequirementPrefill}，额外回传内容来源。
   *
   * @return {@code items}（List&lt;String&gt;）与 {@code source}（task / file / project / none）
   */
  java.util.Map<String, Object> prefillRequirementDetail(String fileId, String lineType);

  /**
   * 管理员专用：全部任务 + 每个任务的工序 + 全部数据组工序。
   * <p>
   * 未配置权限标识，卡口在实现里 —— 非管理员返回 {@code null}。
   *
   * @return {@code {tasks: [...], dataProcesses: [...]}}；非管理员返回 null
   */
  /**
   * 管理员专用：全部任务（分页） / 每个任务的工序 / 数据组工序。
   * <p>
   * 任务量大（历史台账导入后可上万条），故分页返回；
   * 工序只装配当页任务；数据组工序只在第一页回传，避免重复加载。
   *
   * @param pageNum    页码，从 1 开始；为空按 1
   * @param pageSize   每页条数；为空按 50
   * @param keyword    关键字（匹配任务编号 / 需求名称 / 施工单号）；为空不过滤
   * @param groupCodes 组编码（可选）；管理员忽略此参数看全部，派发人员只限本组线路
   * @param filters    附加筛选（均为可选，缺失则不过滤）：
   *                   {@code categories}（逗号分隔串，Service 拆成 List）、
   *                   {@code developUserId}（Long）、
   *                   {@code finishBegin} / {@code finishEnd}（yyyy-MM-dd，
   *                   筛任务实际完成时间 real_finish_time，结束日按整日包含；
   *                   未完成（该列为空）的任务不在结果内）、
   *                   {@code sortBy}（expectAsc / expectDesc，缺省为默认口径）
   * @return {@code {tasks, total, pageNum, pageSize, hasMore, dataProcesses}}；无权访问返回 null
   */
  java.util.Map<String, Object> listAllForAdmin(Integer pageNum, Integer pageSize, String keyword,
                                                java.util.List<String> groupCodes,
                                                java.util.Map<String, Object> filters);

  /**
   * **待派发**列表：已派到本组、但还没建过任何任务的需求。
   *
   * @param groupCode 组编码（system / industrial）；为空时按当前用户管辖的组推
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> listPendingDispatch(String groupCode);

  /**
   * 待二级验收的任务（状态 30 且名下工序全部已完成）。
   */
  java.util.List<SysDevTask> listPendingUpperVerify();

  /**
   * 临时派单的可选需求：已归档、未删除，按关键词模糊搜。
   * groupCode 非空时排除本组已在进行中的表。
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword, String groupCode);

  /**
   * 同项目下的其他已归档需求表（临时派单多选的「一起派」候选）。
   *
   * @param projectId     项目 ID；为空返回空列表
   * @param excludeFileId 排除当前表
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchArchivedByProject(String projectId, String excludeFileId);

  /**
   * 派发人员编辑任务：基本信息 / 增减需求表 / 重算编号。
   *
   * @param body 见实现类注释的入参说明
   * @return 结果（含最终 taskNo）
   */
  AjaxResult updateTaskInfo(java.util.Map<String, Object> body);

  /**
   * 可加入某任务的需求表候选（编辑任务时用）。
   *
   * @param taskId  当前任务ID
   * @param keyword 关键词（可空）
   */
  java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchAttachableFiles(Long taskId, String keyword);

  /**
   * 某任务的编辑变更日志，按时间倒序。
   *
   * @param taskId 任务ID
   */
  java.util.List<com.ruoyi.file.domain.SysDevTaskChangeLog> listChangeLogs(Long taskId);

  /**
   * 工序级换人：只换这一道工序的开发人员，同任务其它工序不动。
   */
  AjaxResult reassignProcess(String processId, Long devUserId, String remark);

  /**
   * 我的任务：按工序负责人筛，每个任务带上工序清单。
   *
   * @param tab '0' 待完成 / '1' 待验收 / '2' 已完成 / 其它 全部
   */
  java.util.List<SysDevTask> listMyDevTasks(String tab);

  /**
   * 某任务关联的需求表清单（「我的任务」的「详情」弹窗用）。
   * <p>
   * 系统线任务额外回传项目名，供前端展示「项目 → 需求表」层级。
   *
   * @param taskId 任务ID
   * @return {@code {taskNo, projectName, lineType, files: [...]}}；任务不存在时返回 null
   */
  java.util.Map<String, Object> taskFilesOf(Long taskId);

  /**
   * 按需生成任务的软件开发任务文档（下载时现场生成，不预先落盘）。
   * <p>
   * 需求列表取该任务所属项目下所有需求表的条目合并；
   * 任务类型按「本任务是否该项目的第一个任务」判定：是则新单，否则升级。
   *
   * @param taskId 任务 ID
   * @param kind   instruction 指示书 / requirements 需求列表
   * @param dir    输出目录（调用方负责事后删除）
   * @return 生成好的文件；任务不存在、非系统线或生成失败时返回 null
   */
  java.io.File generateTaskDoc(Long taskId, String kind, String dir);

  /**
   * 任务休眠：检测表开发完成后才能休眠，休眠中的任务不进待派发与我的任务。
   *
   * @param taskId 任务 ID
   * @return 结果
   */
  AjaxResult sleepTask(Long taskId);

  /**
   * 任务重启：回到可继续派发的状态。
   *
   * @param taskId 任务 ID
   * @return 结果
   */
  AjaxResult wakeTask(Long taskId);

  /**
   * 休眠中的任务：待重启页列表，带模块 / 数据类型 / 工业化编号。
   *
   * @param keyword 按需求表名 / 工业化编号 / 模块型号模糊匹配
   * @return 任务行
   */
  java.util.List<SysDevTask> listSleepingTasks(String keyword);

}
