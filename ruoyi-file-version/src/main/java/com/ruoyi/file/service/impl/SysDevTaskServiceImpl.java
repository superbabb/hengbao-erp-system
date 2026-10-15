package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.service.ISysDevTaskService;
import com.ruoyi.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import static com.ruoyi.common.core.text.Convert.toLong;
import static com.ruoyi.common.utils.DateUtils.parseDate;

/**
 */
@Slf4j
@Service
public class SysDevTaskServiceImpl implements ISysDevTaskService
{
    /** 待派发 */
    private static final String TASK_PENDING = "10";
    /** 进行中 */
    private static final String TASK_DOING = "20";
    /** 待结单（开发人员已提交，等验收 / 关闭） */
    private static final String TASK_TO_CLOSE = "30";
    /** 已结单 */
    private static final String TASK_CLOSED = "40";

    /** 分类：箱盒贴 */
    private static final String CAT_BOXLABEL = "BOXLABEL";
    /** 前缀：箱盒贴 */
    private static final String PREFIX_BOXLABEL = "QS";
    /** 前缀：其余分类 */
    private static final String PREFIX_DEFAULT = "DS";

    /** 工业化线的任务前缀（2026-09-22）：与系统线的 DS 分开，免得两边撞号 */
    private static final String PREFIX_INDUSTRIAL = "IN";

    /** 撞号重试上限 */
    private static final int MAX_RETRY = 20;

    @Autowired
  private SysDevTaskMapper sysDevTaskMapper;

  @Autowired
  private com.ruoyi.file.mapper.FileManageMapper fileManageMapper;

  @Autowired
  private com.ruoyi.file.service.IFileReqFlowService fileReqFlowService;

  @Autowired
  private SysUserMapper sysUserMapper;

  @Autowired
  private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

  @Autowired
  private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

  /**
   * 需求收口（2026-09-29）：任务关闭后不再自己判定「任务是否全部结单」，
   * 改为调 {@code IFileAssignService#tryFinish} —— 收口走**唯一**一套口径。
   */
  @Autowired
  private com.ruoyi.file.service.IFileAssignService fileAssignService;

  /** 需求级操作日志（强行关闭时留痕） */
  @Autowired
  private com.ruoyi.file.service.IFileOperLogService fileOperLogService;

  /** 项目实体（C-b / 2026-10-13）：系统线派发时解析 / 新建项目 */
  @Autowired
  private com.ruoyi.file.service.ISysProjectService sysProjectService;

  /** 派发级记录（查组级那条，作为 source_assign_id） */
  private static final String LEVEL_GROUP = "group";

  /** 工序记录初始状态：未开始 */
  private static final String PROCESS_NOT_STARTED = "0";

  /**
   * 工序**完结**的两个状态（阶段 3 / 2026-10-15）。
   * '2' 验收通过；'9' 已作废 —— 作废是终态，与 FileAssignServiceImpl 同口径。
   */
  private static final String PROCESS_FINISHED = "2";
  private static final String PROCESS_VOID = "9";

    /* ================================================================
       查询
       ================================================================ */

    @Override
    public List<SysDevTask> selectSysDevTaskList(SysDevTask query)
    {
        return sysDevTaskMapper.selectSysDevTaskList(query);
    }

    @Override
    public SysDevTask selectSysDevTaskById(Long taskId)
    {
        if (taskId == null)
        {
            return null;
        }
        return sysDevTaskMapper.selectSysDevTaskById(taskId);
    }

    /* ================================================================
       新增 / 修改 / 删除
       ================================================================ */

    /**
     * S11（2026-09-22）：工业化组的「删除重派」—— 把派错的任务整个撤掉，让该支线回到「待派发」。
     * <p>
     * 为什么工业化组用删除重派、系统组用换人（T13）：工业化线一个任务下挂多道工序、
     * 工序之间有先后关系，中途换人会把「谁在哪一道上」搅乱，不如整单重来干净；
     * 系统线通常是单人单工序，原地换人更省事，也保留历史。
     * <p>
     * 动作 = **物理删掉该任务下的工序** + 软删任务本身。
     * 工序必须删：{@code sys_file_dev_process} 没有软删标记，而「待派发」的判据正是
     * 查工序表（{@code selectAllProcessCodes}）—— 有过工序记录，这条支线就仍算「已派」，
     * 页面上不会重新出现，也就无从重派。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult deleteAndRedispatch(String fileId, String lineType)
    {
        if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(lineType))
        {
            return AjaxResult.error("缺少参数：fileId / lineType");
        }
        // 前端拿不到 taskId（「待派人」的行是 DevAssignVo）——按「一条线一个任务」反查
        SysDevTask exist = sysDevTaskMapper.selectUnfinishedByFileAndLine(fileId, lineType);
        if (exist == null)
        {
            return AjaxResult.error("这条线没有未结单的任务（可能已结单，或尚未派发）");
        }
        Long taskId = exist.getTaskId();
        if (TASK_CLOSED.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不能删除重派");
        }
        if (!isIndustrialLine(exist.getLineType()))
        {
            return AjaxResult.error("删除重派只用于工业化线；系统线请用「更换人员」");
        }
        int processes = sysDevTaskMapper.deleteProcessesByTaskId(taskId);
        sysDevTaskMapper.deleteSysDevTaskById(taskId);
        log.info("[DevTask] 删除重派 taskId={} taskNo={} 线={} 清掉工序 {} 道",
                taskId, exist.getTaskNo(), exist.getLineType(), processes);
        return AjaxResult.success("已删除，该线可重新派发");
    }

    /* ================================================================
       编号生成
       ================================================================ */

    @Override
    public String previewNextTaskNo(String category, String lineType)
    {
        return buildNextTaskNo(category, lineType);
    }

    /** 是不是工业化线的支线（industrial_dev / industrial_test） */
    private boolean isIndustrialLine(String lineType)
    {
        return lineType != null && lineType.startsWith("industrial");
    }

    /**
     * 找某条线**已有的任务**（2026-09-30；2026-10-14 阶段 1 改判据）。
     * <p>
     * 一条线只该有一个任务 —— 串行派发会多次调 {@code dispatchTasks}，
     * 每次都新建就会攒出一堆任务（工业化开发派四道就出四个）。
     * <p>
     * <b>判据分两条（阶段 1）：</b>
     * <ul>
     *   <li><b>传了 projectId</b>（系统线）→ 按 {@code project_id + lineType} 找。
     *       这是「一个项目一个任务」的落点 —— 从项目下任意一张表进来都找到同一个任务，
     *       不会因为换了入口表就新建第二个编号。</li>
     *   <li><b>没传</b>（工业化线 / 数据组线）→ 沿用原判据 {@code sourceAssignId + lineType}，
     *       与改动前逐行等价。</li>
     * </ul>
     * <p>
     * ⚠ 为何用 Java 层分叉、而不是在 SQL 里写
     * {@code (project_id = ? or (project_id is null and ? is null))}：
     * 工业化线的 project_id 恒为 NULL。若在 SQL 里无条件带 project_id 等值过滤，
     * 所有工业化任务会因「NULL = NULL 不成立」而**互相匹配不到、连自己都找不到** ——
     * 那会让每次串行派发都新建一个任务。分叉写更直白，也把「只有系统线走项目」
     * 这条约束固定在代码里。
     * <p>
     * 历史遗留可能真有多条，取**任务号最小的**（先建的那个），后续都往它上面挂。
     *
     * @param projectId      项目 ID；非空时优先按它找（仅系统线会传）
     * @param sourceAssignId 来源组级派发记录 ID；无项目时用它
     * @param lineType       支线编码
     * @return 已有的任务；没有则返回 {@code null}（调用方据此新建）
     */
  private SysDevTask findTaskByLine(String projectId, String sourceAssignId, String lineType)
  {
      if (StringUtils.isEmpty(lineType))
      {
          return null;
      }
      SysDevTask q = new SysDevTask();
      q.setLineType(lineType);
      if (StringUtils.isNotEmpty(projectId))
      {
          // 系统线：按项目定位（「一个项目一个任务」）
          q.setProjectId(projectId);
      }
      else
      {
          // 工业化线 / 数据组线：原判据。sourceAssignId 为空时无法定位 → 视为（待）新建
          if (StringUtils.isEmpty(sourceAssignId))
          {
              return null;
          }
          q.setSourceAssignId(sourceAssignId);
      }
      java.util.List<SysDevTask> list = sysDevTaskMapper.selectSysDevTaskList(q);
      if (list == null || list.isEmpty())
      {
          return null;
      }
      SysDevTask first = null;
      for (SysDevTask t : list)
      {
          if (first == null)
          {
              first = t;
          }
          else if (t.getTaskNo() != null && first.getTaskNo() != null
                  && t.getTaskNo().compareTo(first.getTaskNo()) < 0)
          {
              first = t;
          }
      }
      return first;
  }

  /** 找工序定义在支线清单里的下标（按 seq 顺序）；找不到返回 -1 */
    private int indexOfProcess(java.util.List<DevLineEnum.ProcessDef> defs, String code)
    {
        if (defs == null || code == null)
        {
            return -1;
        }
        for (int i = 0; i < defs.size(); i++)
        {
            if (code.equals(defs.get(i).getCode()))
            {
                return i;
            }
        }
        return -1;
    }

  @Override
  public java.util.Map<String, Object> listAllForAdmin()
  {
      /*
       * 管理员专用页（2026-09-30）。
       *
       * 按用户要求**不建权限标识**（不占 sys_menu 的 perms），
       * 所以卡口只能在这里 —— 非管理员一律返回 null，由 Controller 报错。
       * 这是唯一的一道门，别在别处放宽。
       */
      if (!SecurityUtils.isAdmin())
      {
          log.warn("[DevTask] 非管理员访问全部任务视图，已拒绝：{}", curUser());
          return null;
      }

      java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();

      // 全部任务（不过滤组、不过滤状态），每个任务带上它的工序
      java.util.List<SysDevTask> tasks = sysDevTaskMapper.selectSysDevTaskList(new SysDevTask());
      if (tasks == null)
      {
          tasks = new java.util.ArrayList<>();
      }
      for (SysDevTask t : tasks)
      {
          t.setProcesses(fileDevProcessMapper.selectByTaskId(t.getTaskId()));
      }
      result.put("tasks", tasks);

      // 数据组的工序：没有任务，只能按 line_type 直接捞
      java.util.List<FileDevProcess> dataPros = fileDevProcessMapper.selectDataLineProcesses();
      result.put("dataProcesses", dataPros == null ? new java.util.ArrayList<>() : dataPros);

      log.info("[DevTask] 管理员全部任务视图：任务={} 数据组工序={}",
              tasks.size(), dataPros == null ? 0 : dataPros.size());
      return result;
  }

  @Override
  public java.util.List<java.util.Map<String, Object>> listProcessDefs(String fileId, String lineType)
  {
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return new java.util.ArrayList<>();
      }
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      java.util.Set<String> finished = new java.util.HashSet<>();

      /*
       * 阶段 3（2026-10-15）：任务视角的记录 —— 用于**补充**文件视角。
       *
       * 多表项目里工序只挂主表（甲），其余表（乙/丙）只经 task_file 关联 ——
       * 不补充的话，乙的派发页会把「已派」显示成「待派发」。
       *
       * ⚠ 它不是文件视角的「超集」：返工行（{@code reworkLine} 写的）
       * 不带 task_id，不在任务视角里。所以不能只用它 —— 必须与文件视角取并集
       * （见下方两段填充）。
       *
       * 数据组自助线（工序无 task_id）/ 临时建任务 / 无任务关联的历史数据
       * → 返回 null，此时只有文件视角，与改动前一致。
       */
      java.util.List<FileDevProcess> scopedRecords = resolveTaskScopedProcesses(fileId, lineType);
      /*
       * 这条支线是不是**已经结单**。
       *
       * 一条支线可能在**一道工序都没建**的情况下就已经结单 ——
       * 工业化线二选一时，没被选中的那条线做完就结束了，工序表里什么痕迹都没有：
       * 上面两个集合都是空的，每一道工序看上去都「没派过、可以派」。
       * 光看工序记录判断不出这条线已经关了，所以要拿任务表来把关。
       *
       * 判据：本需求 + 本支线已有 '40' 的任务 → 整条线不再可派。
       * 注意只卡 '40'：进行中('20')的任务还要继续派后面的工序，不能一起卡死。
       */
      boolean lineClosed = false;
      if (StringUtils.isNotEmpty(fileId))
      {
          /*
           * 2026-10-08 修：改用 selectAllProcessCodes —— **只要有过记录就算派过**。
           *
           * 原先走的是「只看在办」的口径（status in ('0','1')）。
           * 于是已经验收通过('2')的工序从集合里消失，
           * isDispatched 变成 false，派发人员又能把同一道工序再派一次。
           * IN261008-07 任务下出现两条同为「工业化开发」的工序就是这么来的。
           *
           * 重做不走这里 —— 要重做走「临时派单」（返工）。
           */
          /*
           * 阶段 3（2026-10-15）：这里**保持原逻辑**（按文件查），不跳过。
           *
           * 为何不只用任务视角（初版设计有缺陷，复核指出）：
           *   1. 返工（{@code reworkLine}）写的工序行**不带 task_id** ——
           *      只用任务视角会把它漏掉；
           *   2. 同一 (file_id, line_type) 理论上可能有多个任务，
           *      取 {@code tasks.get(0)} 未必是承载该文件工序的那个。
           * 两者都会让「已派」显示成「待派发」（前端直接信任这些标记）。
           *
           * 所以改为**并集**：这里先取文件视角（不丢任何本表行），
           * 下面再加任务视角补充（见 recordByCode 之后那段）。
           */
          java.util.List<String> dc = sysDevTaskMapper.selectAllProcessCodes(fileId, lineType);
          if (dc != null)
          {
              dispatched.addAll(dc);
          }
          java.util.List<String> fc = sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType);
          if (fc != null)
          {
              finished.addAll(fc);
          }
          lineClosed = sysDevTaskMapper.countClosedTaskByLine(fileId, lineType) > 0;
      }

      /*
       * 工序记录：谁在做、做到哪、什么时候完成的、备注（2026-10-09 加）。
       *
       * 上面两个集合只有**编码**，不够 —— 逐工序派发页的「工序明细表」
       * 要显示承接人与完成时间。记录在 sys_file_dev_process 里，按 processCode 索引。
       *
       * 阶段 3（2026-10-15）：两个视角取**并集**。
       *   · 先文件视角（原逻辑）—— 含本表所有行（含返工行，其 task_id 为空）；
       *   · 再任务视角**补充** —— 多表项目里工序只挂主表，
       *     乙/丙 靠这一步才能看到「已派」（否则显示成「待派发」）。
       *
       * Map 冲突时**文件视角优先**：工序真正挂在哪张表，就用哪条记录。
       * 这样对「工序挂本表」的常规场景，结果与改动前**逐行相同**；
       * 任务视角只补文件视角没有的 code。
       */
      java.util.Map<String, FileDevProcess> recordByCode = new java.util.HashMap<>();
      if (StringUtils.isNotEmpty(fileId))
      {
          java.util.List<FileDevProcess> records = fileDevProcessMapper.selectByFileId(fileId);
          if (records != null)
          {
              for (FileDevProcess r : records)
              {
                  if (lineType.equals(r.getLineType()) && r.getProcessCode() != null)
                  {
                      recordByCode.put(r.getProcessCode(), r);
                  }
              }
          }
      }
      if (scopedRecords != null)
      {
          for (FileDevProcess r : scopedRecords)
          {
              if (lineType.equals(r.getLineType()) && r.getProcessCode() != null)
              {
                  dispatched.add(r.getProcessCode());
                  if (PROCESS_FINISHED.equals(r.getStatus()) || PROCESS_VOID.equals(r.getStatus()))
                  {
                      finished.add(r.getProcessCode());
                  }
                  // 只补缺 —— 文件视角已填的不覆盖
                  if (!recordByCode.containsKey(r.getProcessCode()))
                  {
                      recordByCode.put(r.getProcessCode(), r);
                  }
              }
          }
      }

      java.util.List<DevLineEnum.ProcessDef> defs = line.getProcesses();
      java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
      for (int i = 0; i < defs.size(); i++)
      {
          DevLineEnum.ProcessDef def = defs.get(i);
          boolean isDispatched = dispatched.contains(def.getCode());
          boolean isFinished = finished.contains(def.getCode());
          /*
           * 可派判定。
           * 2026-10-08：**无需求表时全部可派** —— 那种任务是「一次把这条线的工序都建出来」，
           * 没有「前序先做完」这回事（后端派发时也跳过了串行校验，两边口径要一致）。
           */
          boolean dispatchable;
          if (StringUtils.isEmpty(fileId))
          {
              dispatchable = true;
          }
          else if (lineClosed)
          {
              // 这条线已经结单 → 谁都不该再派
              dispatchable = false;
          }
          else
          {
              // 可派 = 未派过 且 前面每一道都已完结（'2' 验收通过 / '9' 已作废）
              dispatchable = !isDispatched;
              for (int j = 0; dispatchable && j < i; j++)
              {
                  if (!finished.contains(defs.get(j).getCode()))
                  {
                      dispatchable = false;
                  }
              }
          }
          java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
          row.put("processCode", def.getCode());
          row.put("processName", def.getName());
          row.put("needAttach", def.isNeedAttach() ? "1" : "0");
          row.put("dispatched", isDispatched);
          // 2026-09-30：已完结的工序前端要显示「已完成」而不是「已派」
          row.put("finished", isFinished);
          row.put("dispatchable", dispatchable);
          // 2026-10-09：明细表要的字段（没记录时全为 null，前端显示 --）
          FileDevProcess rec = recordByCode.get(def.getCode());
          row.put("processId", rec == null ? null : rec.getProcessId());
          row.put("seqNo", rec == null ? null : rec.getSeqNo());
          row.put("status", rec == null ? null : rec.getStatus());
          row.put("devUserName", rec == null ? null : rec.getDevUserName());
          row.put("devFinishTime", rec == null || rec.getDevFinishTime() == null
                  ? null
                  : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(rec.getDevFinishTime()));
          row.put("devRemark", rec == null ? null : rec.getDevRemark());
          rows.add(row);
      }
      return rows;
  }

    /**
     * 造下一个编号：{@code 前缀 + yyMMdd + "-" + 序号}，序号按天递增。
     * <p>
     * 纯预演，不占号 —— 真正的冲突由新增时的查重与唯一索引兜底。
     */
    private String buildNextTaskNo(String category, String lineType)
    {
        // 前缀优先级：工业化线 → IN；其余按分类 QS / DS（2026-09-22）
        String prefix = isIndustrialLine(lineType)
                ? PREFIX_INDUSTRIAL
                : (CAT_BOXLABEL.equals(category) ? PREFIX_BOXLABEL : PREFIX_DEFAULT);
        String datePart = new SimpleDateFormat("yyMMdd").format(new Date());
        String head = prefix + datePart + "-";

        String max = sysDevTaskMapper.selectMaxTaskNoByPrefix(head);
        int seq = 1;
        if (StringUtils.isNotEmpty(max))
        {
            int dash = max.lastIndexOf('-');
            if (dash >= 0 && dash + 1 < max.length())
            {
                try
                {
                    seq = Integer.parseInt(max.substring(dash + 1).trim()) + 1;
                }
                catch (NumberFormatException e)
                {
                    // 历史脏数据（序号不是数字）：退化为按当天条数 + 1，
                    // 保证总能给出一个号，而不是让新增整个失败。
                    log.warn("[DevTask] 编号序号无法解析，按序 1 处理：{}", max);
                }
            }
        }
        return head + String.format("%02d", seq);
    }

    /* ================================================================
       状态流转
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult closeTask(Long taskId, String remark, boolean force, boolean finishAll)
    {
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (TASK_CLOSED.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("该任务已结单");
        }

        String st = exist.getTaskStatus();
        int affected = 0;
        if (finishAll)
        {
            /*
             * 「完成」（2026-09-29）：把未完结的工序一并**落成已完成**，再关掉任务。
             *
             * 与「关闭任务」（强行关闭）相对 —— 那个把未完结的置为「已作废」。
             * 这里是「活算干完了，一并落账」：status 置 '2'，
             * 并记下操作人与时间，便于回溯是谁批量标记的。
             */
            if (TASK_PENDING.equals(st))
            {
                return AjaxResult.error("任务尚未派发，无法完成");
            }
            affected = fileDevProcessMapper.markProcessesFinishedByTaskId(taskId,
                    SecurityUtils.getUsername(), nick(), "随任务完成一并标记完成");
            log.warn("[DevTask] 完成任务 taskId={} 一并标记完成的工序数={} 用户={}",
                    taskId, affected, SecurityUtils.getUsername());
        }
        else if (force)
        {
            /*
             * 强行关闭（2026-09-29）：不要求工序全部验收完。
             *
             * 未完结（0/1）的工序一并置为「已作废」(9)，让这条线在
             * 「线是否完成」的判定里能收口；已完成的（2）不动。
             * 时间线上会记一条需求级操作，说明这是强行终止 ——
             * **不伪造验收记录**。
             */
            if (TASK_PENDING.equals(st))
            {
                return AjaxResult.error("任务尚未派发，无法关闭");
            }
            affected = fileDevProcessMapper.markProcessesVoidByTaskId(taskId,
                    "任务被强行关闭，该工序终止");
            log.warn("[DevTask] 强行关闭 taskId={} 作废工序数={} 用户={}",
                    taskId, affected, SecurityUtils.getUsername());
        }
        else if (!TASK_TO_CLOSE.equals(st))
        {
            return AjaxResult.error("只有「待结单」的任务才能确认关闭（当前："
                    + statusLabel(st) + "）");
        }

        SysDevTask update = new SysDevTask();
        update.setTaskId(taskId);
        update.setTaskStatus(TASK_CLOSED);
        update.setCloseBy(SecurityUtils.getUsername());
        update.setCloseTime(DateUtils.getNowDate());
        if (StringUtils.isNotEmpty(remark))
        {
            update.setRemark(remark);
        }
        update.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(update);
        log.info("[DevTask] 任务关闭 taskId={} force={} finishAll={} 完成时间={} 关闭时间={}",
                taskId, force, finishAll, exist.getRealFinishTime(), update.getCloseTime());

        // 阶段 2（2026-10-14）：任务关联的全部需求表 —— 收口与日志都逐张处理。
        java.util.List<String> closeFileIds = resolveTaskFileIds(taskId, exist.getSourceFileId());

        if (affected > 0)
        {
            writeCloseLog(exist, closeFileIds, affected, remark, finishAll);
        }

        // 需求收口：走唯一一套口径（IFileAssignService.tryFinish），逐张推进。
        // 未满足条件的表返回 null（人工处理），不计入结果。
        AjaxResult finishResult = null;
        for (String fid : closeFileIds)
        {
            AjaxResult r = fileAssignService.tryFinish(fid, "开发任务已结单，自动标记需求已完成");
            if (r != null && !r.isSuccess())
            {
                // 错误优先：多张表时有任一张报错就不能报「已完成」
                finishResult = r;
                break;
            }
            if (r != null && finishResult == null)
            {
                finishResult = r;
            }
        }
        if (finishResult != null)
        {
            return finishResult;
        }
        if (affected > 0)
        {
            return AjaxResult.success(finishAll
                    ? "已完成（" + affected + " 道工序一并标记为已完成）"
                    : "已强行关闭（" + affected + " 道未完成工序已作废）");
        }
        return AjaxResult.success("已结单");
    }

    /**
     * 任务关联的需求表 ID 列表（阶段 2 / 2026-10-14）。
     * <p>
     * 取中间表 {@code sys_dev_task_file}；为空时（老数据 / 临时建任务）
     * 回退为单个 {@code sourceFileId}。
     *
     * @param taskId         任务ID
     * @param fallbackFileId 中间表无记录时的回退值（主文件）
     * @return file_id 列表；两者皆空时返回空列表
     */
    private java.util.List<String> resolveTaskFileIds(Long taskId, String fallbackFileId)
    {
        java.util.List<String> ids = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
        if (ids != null && !ids.isEmpty())
        {
            return ids;
        }
        java.util.List<String> one = new java.util.ArrayList<>();
        if (StringUtils.isNotEmpty(fallbackFileId))
        {
            one.add(fallbackFileId);
        }
        return one;
    }

    /**
     * 关闭任务时逐张写需求级操作记录（阶段 2 / 2026-10-14）。
     * <p>
     * 两种文案：finishAll → 「已完成，N 道工序一并标记完成」；
     * 强行关闭 → 「被强行关闭，N 道未完成工序终止」。
     * 日志失败不影响关闭本身。
     */
    private void writeCloseLog(SysDevTask task, java.util.List<String> fileIds,
                               int affected, String remark, boolean finishAll)
    {
        for (String fid : fileIds)
        {
            try
            {
                FileManage fileManage = fileManageMapper.selectFileManageById(fid);
                if (fileManage != null)
                {
                    String text = finishAll
                            ? "任务「" + task.getTaskNo() + "」已完成，" + affected + " 道工序一并标记完成"
                            : "任务「" + task.getTaskNo() + "」被强行关闭，" + affected + " 道未完成工序终止";
                    if (StringUtils.isNotEmpty(remark))
                    {
                        text = text + "：" + remark;
                    }
                    fileOperLogService.insertFileOperLog(fileManage,
                            finishAll ? "finish" : "force_close",
                            null, null, text, null, null);
                }
            }
            catch (Exception e)
            {
                log.error("写任务关闭日志失败：taskId={} fileId={}", task.getTaskId(), fid, e);
            }
        }
    }


    /* ================================================================
       辅助
       ================================================================ */


  @Override
  public SysDevTask getForDownload(Long taskId)
  {
      return sysDevTaskMapper.selectSysDevTaskById(taskId);
  }

  /* ================================================================
      S3.5：派发层 → 任务
     ================================================================ */

  @Override
  @Transactional(rollbackFor = Exception.class)
    // 并发派发会算出同一个编号（编号是「查当天最大号 + 1」算的），被 uk_sys_dev_task_no 挡下 ——
  // 实测报过重复键 DS260922-01（前端一次派两条支线时并发调进来）。派发是低频操作，串行化无碍。
  public synchronized AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
                                  String projectType, String category, String orderNo,
                                  String projectName, String projectId, boolean createNewProject,
                                  java.util.List<String> fileIds,
                                  java.util.List<java.util.Map<String, Object>> items, String remark)
  {
      log.info("[DevTask] 按工序派人：fileId={} lineType={} projectType={} category={} orderNo={} projectName={} projectId={} createNewProject={} fileIds={} 工序数={} 用户={}",
              fileId, lineType, projectType, category, orderNo, projectName, projectId, createNewProject,
              fileIds, items == null ? 0 : items.size(), curUser());
      if (StringUtils.isEmpty(lineType))
      {
          return AjaxResult.error("支线不能为空");
      }
      /*
       * 2026-10-08：{@code fileId} **允许为空** —— 临时派单里新增了「无需求表直接建任务」入口。
       * 那种任务的 source_file_id 就是 NULL，其余流程（编号、工序、验收）一模一样。
       */
      if (items == null || items.isEmpty())
      {
          return AjaxResult.error("请至少为一道工序选择开发人员");
      }
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return AjaxResult.error("无效的支线：" + lineType);
      }
      DevGroupEnum group = groupOfLine(line);
      if (group == null)
      {
          return AjaxResult.error("支线「" + line.getLabel() + "」没有对应的组");
      }

      // 只认子组：数据组是自助式，没有派人这一步
      if (!group.requiresStaff())
      {
          return AjaxResult.error("「" + group.getLabel() + "」是自助式线，不需要派人");
      }

      /*
       * 工业化线二选一（2026-10-13）。
       *
       * 工业化组有两条支线（开发 / 测试），但同一需求只能走**一条** ——
       * 一条被派发过，另一条就不能再派。
       * 前端会把另一条支线锁住（不可选），但**这里是接口侧真闸门** ——
       * 否则直接调接口照样能往另一条线派活。
       *
       * 判据：本需求 + 本组**另一条**支线是否已有任务（**不限状态**）。
       * 只算「已被选过」，不管做完没 —— 二选一问的就是选没选。
       * 临时建任务（无需求表）不涉及二选一，跳过。
       */
      if (group == DevGroupEnum.INDUSTRIAL && StringUtils.isNotEmpty(fileId))
      {
          /*
           * 本线**已有任务**时不拦 —— 两种情形需要放行：
           *   1. 同一支线串行派后续工序（派第二道时本线已有任务）
           *   2. 历史数据：二选一规则之前两条线都建过任务，
           *      若不加这一句，这些需求的两条线会互相把对方锁死，
           *      未完成的工序再也派不出去。
           * 真正要拦的只有「本线还没开工、另一条已经被选走」。
           */
          if (sysDevTaskMapper.countTaskByFileAndLine(fileId, lineType) == 0)
          {
              for (String sibling : DevGroupEnum.lineCodesOf(group.getCode()))
              {
                  if (sibling.equals(lineType))
                  {
                      continue;
                  }
                  if (sysDevTaskMapper.countTaskByFileAndLine(fileId, sibling) > 0)
                  {
                      DevLineEnum sibLine = DevLineEnum.of(sibling);
                      return AjaxResult.error("本需求已选择「"
                              + (sibLine == null ? sibling : sibLine.getLabel())
                              + "」，工业化线只能走一条，不能再派「" + line.getLabel() + "」");
                  }
              }
          }
      }

      /*
       * C-d（2026-10-13）：本任务要关联的**全部**需求表。
       *
       * 系统线可以一次派发项目下的多张表（前端勾选后经 fileIds 传入），
       * 它们共用同一个任务编号 —— 这就是「一次派发覆盖项目下全部表」。
       *
       * 其余线（工业化 / 数据）恒为单表：fileIds 不传，行为与改动前完全一致。
       *
       * 主文件（列表第一个）承载两件事：
       *   1. sys_dev_task.source_file_id（展示/兼容字段）
       *   2. 工序记录的 file_id（工序仍挂在代表性的一张表上；
       *      系统线只有一道 sys_dev，无串行风险）
       * 全部表则写入中间表 sys_dev_task_file，供读路径使用（C-c）。
       */
      java.util.List<String> targetFileIds = new java.util.ArrayList<>();
      if (DevLineEnum.SYSTEM == line && fileIds != null && !fileIds.isEmpty())
      {
          for (String fid : fileIds)
          {
              if (StringUtils.isNotEmpty(fid) && !targetFileIds.contains(fid))
              {
                  targetFileIds.add(fid);
              }
          }
      }
      if (targetFileIds.isEmpty() && StringUtils.isNotEmpty(fileId))
      {
          targetFileIds.add(fileId);
      }
      // 参数降级为「主文件」—— 下面所有原有用到 fileId 的逻辑（串行校验、
      // 工序挂载、source_file_id、来源派发记录）自动跟随主文件，不必逐处改
      if (!targetFileIds.isEmpty())
      {
          fileId = targetFileIds.get(0);
      }
      log.info("[DevTask]   本次关联需求表 {} 张，主文件={}", targetFileIds.size(), fileId);

      /*
       * 项目类型 / 分类（2026-09-30）。
       *
       * 计划里这两个字段是必填（ver2-开发方案与计划.md:70-71），
       * 而且 category 决定任务编号前缀（箱盒贴 QS、其余四种 DS）。
       *
       * 只有**系统线**要填 —— 工业化线的编号走 IN 前缀、与分类无关
       * （同文档 :604），所以对它不强制。
       */
      if (!isIndustrialLine(lineType))
      {
          if (StringUtils.isEmpty(projectType))
          {
              return AjaxResult.error("请选择项目类型（A/B/C/D 类）");
          }
          if (StringUtils.isEmpty(category))
          {
              return AjaxResult.error("请选择分类（通讯/社保/金融/箱盒贴/其它）");
          }
      }

      /*
       * 项目名称（C-b / 2026-10-13）。
       *
       * 只有**系统线**处理 —— 其他线一律忽略，保证「非系统线完全透明」。
       * 前端已在系统线的「派发信息」区加了可模糊检索的输入框，这里负责落库：
       *   - 传了 projectId  → 归入已有项目（名称以库里的为准）
       *   - 只传了名称       → 新建项目（允许重名，不拦截）
       *   - 都没传           → 不涉及项目，任务名称回退文件名（与改动前一致）
       *
       * 名字算出来存进 effectiveProjectName，下面建任务时用它快照到任务上。
       */
      String effectiveProjectName = null;
      /*
       * 阶段 1（2026-10-14）：项目 ID 同样提到方法级 —— 建任务 / 复用任务时都要用它。
       * 为什么不像 proj 那样留在块内：proj 声明在下面的 if 块里，块外拿不到。
       * 工业化线 / 数据组线恒为 null（赋值只在 `SYSTEM == line` 的块里），
       * 所以「仅系统组进项目体系」这条约束由作用域本身保证。
       */
      String effectiveProjectId = null;
      /*
       * 2026-10-15：进入条件从「名称非空」改为「**名称非空 或 勾选新建**」。
       *
       * 以前只要填了名称就往项目体系里走，由 resolveOrCreate 自己判断
       * 「归入还是新建」—— 于是「未勾选新建、却敲了个新名字」会静默建档。
       * 现在意图由复选框显式给出（createNewProject），这里只负责把
       * 「本次是否涉及项目」筛出来：
       *   · 勾选新建 → 必须有名称（否则无从命名，resolveOrCreate 返回 null）
       *   · 未勾选   → 必须有名称（对应选中项目名），resolveOrCreate 只归入
       */
      if (DevLineEnum.SYSTEM == line && StringUtils.isNotEmpty(fileId)
              && StringUtils.isNotEmpty(projectName))
      {
          SysProject proj = sysProjectService.resolveOrCreate(projectId, projectName, createNewProject);
          if (proj != null)
          {
              /*
               * 2026-10-15：**跨项目搬家护栏**（复核提出，确认成立）。
               *
               * 「同时派发的其他需求表」清单来自本组待派列表，系统线是按项目归并的 ——
               * 其中可能含**别的项目**的代表表。旧代码无条件把 targetFileIds
               * 全部回写成本项目的 project_id，等于静默把表从别项目搬走；
               * 而项目管理页面是只读的，搬错了没有界面能搬回去。
               *
               * 前端已过滤（otherFiles），这里是后端兜底（防止绕过界面直调接口）：
               * 目标表已有 project_id 且不等于本次项目 → 拒绝整单。
               * 首次归并不受影响（那时表还没归属，project_id 为空）。
               */
              java.util.List<String> foreign = new java.util.ArrayList<>();
              for (String fid : targetFileIds)
              {
                  FileManage exist = fileManageMapper.selectFileManageById(fid);
                  if (exist != null && StringUtils.isNotEmpty(exist.getProjectId())
                          && !exist.getProjectId().equals(proj.getProjectId()))
                  {
                      foreign.add(StringUtils.isNotEmpty(exist.getFileName())
                              ? exist.getFileName() : fid);
                  }
              }
              if (!foreign.isEmpty())
              {
                  log.warn("[DevTask] 拒绝派发：以下需求表已归属其他项目：{}", foreign);
                  return AjaxResult.error("这些需求表已归属其他项目，不能一并派入本项目："
                          + String.join("、", foreign));
              }

              effectiveProjectName = proj.getProjectName();
              effectiveProjectId = proj.getProjectId();
              // 写回**每一张**表：project_id 是关联键，project_name 是展示冗余。
              // C-d：多表派发时它们同属一个项目，要一起回写。
              for (String fid : targetFileIds)
              {
                  FileManage fileUpd = new FileManage();
                  fileUpd.setFileId(fid);
                  fileUpd.setProjectId(proj.getProjectId());
                  fileUpd.setProjectName(effectiveProjectName);
                  fileUpd.setUpdateBy(SecurityUtils.getUsername());
                  fileUpd.setUpdateTime(DateUtils.getNowDate());
                  fileManageMapper.updateFileManage(fileUpd);
              }
              log.info("[DevTask] 项目关联已写入需求表 {} 张：projectId={} projectName={}",
                      targetFileIds.size(), proj.getProjectId(), effectiveProjectName);
          }
      }

      // 已经派过人的工序 —— 真相在**工序表**里：一任务多工序之后，
      // 工序编码不再存在任务表的 process_code 列上（2026-09-22）
      // 2026-10-08：无需求表时 fileId 为空，这两项按空的算（新任务下本来也没有既存工序）
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      if (StringUtils.isNotEmpty(fileId))
      {
          /*
           * 2026-10-08 修：改用 selectAllProcessCodes —— **只要有过记录就算派过**。
           *
           * 旧口径 status in ('0','1') 漏掉已完成的工序（'2'），下面那道
           * dispatched.contains(...) 的重复派拦截就形同虚设，同一道工序能被再派一次
           * —— IN261008-07 任务下堆出两条「工业化开发」就是这么来的。
           */
          java.util.List<String> dispatchedCodes = sysDevTaskMapper.selectAllProcessCodes(fileId, lineType);
          if (dispatchedCodes != null)
          {
              dispatched.addAll(dispatchedCodes);
          }
          /*
           * 这条支线**已经结单** → 拒绝派发。
           *
           * 结单的支线可能一道工序都没建，光看工序表看不出这条线已经关了，
           * 前端那边的 dispatchable 只是一个展示态；这里是接口侧的真闸门 ——
           * 否则直接调接口照样能往已结单的支线上派活（PPT测试那条就是这么漏的）。
           *
           * 只卡 '40'：进行中('20')的任务还要继续派后面的工序（串行派发靠这个）。
           */
          if (sysDevTaskMapper.countClosedTaskByLine(fileId, lineType) > 0)
          {
              return AjaxResult.error("支线「" + line.getLabel() + "」已经结单，不能再派工序");
          }
      }

      /*
       * 工序**串行**校验（2026-09-30）。
       *
       * 计划口径：同一支线内按 seq_no 顺序推进（上传审核与任务流转-实施方案.md:622 / Q22）。
       * 用户 2026-09-30 明确为**派发期**串行 —— 「完成并确认前面一个工序，才能派发下一个工序」。
       *
       * 判据：本次要派的每一道工序，它在 DevLineEnum 里**前面**的那些工序必须都已完结。
       * 「已完结」= 工序记录 status='2'（验收通过）或 '9'（已作废）——
       * 作废是终态，不该把后面的活卡死。
       * 未派过的工序在表里根本没有记录，自然不算完结 —— 这正是要的效果：
       * 一次只能派出「前序都做完」的那一道。
       *
       * ⚠ 返工（reworkLine）不走这里，不受串行约束。
       */
      java.util.Set<String> finished = new java.util.HashSet<>();
      if (StringUtils.isNotEmpty(fileId))
      {
          java.util.List<String> finishedCodes = sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType);
          if (finishedCodes != null)
          {
              finished.addAll(finishedCodes);
          }
      }
      /*
       * 2026-10-08：**无需求表的任务不做串行校验**。
       * 那种任务本来就是「一次把这条线要做的工序都建出来」——
       * 没有前面那几次派发可依，卡串行只会让第一道之后的全派不出去。
       */
      java.util.List<DevLineEnum.ProcessDef> defs = line.getProcesses();
      if (StringUtils.isNotEmpty(fileId))
      {
          for (java.util.Map<String, Object> item : items)
          {
              String code = item.get("processCode") == null ? null : String.valueOf(item.get("processCode"));
              int idx = indexOfProcess(defs, code);
              if (idx < 0)
              {
                  return AjaxResult.error("支线「" + line.getLabel() + "」里没有工序：" + code);
              }
              for (int i = 0; i < idx; i++)
              {
                  DevLineEnum.ProcessDef prev = defs.get(i);
                  if (!finished.contains(prev.getCode()))
                  {
                      return AjaxResult.error("「" + prev.getName() + "」还没有完成，不能先派「"
                              + defs.get(idx).getName() + "」—— 这道线要按工序顺序一道一道派");
                  }
              }
          }
      }
      else
      {
          // 无需求表：只需确认工序编码合法
          for (java.util.Map<String, Object> item : items)
          {
              String code = item.get("processCode") == null ? null : String.valueOf(item.get("processCode"));
              if (indexOfProcess(defs, code) < 0)
              {
                  return AjaxResult.error("支线「" + line.getLabel() + "」里没有工序：" + code);
              }
          }
      }

      // 找来源派发记录（组级那条）—— 用作幂等判据
      // 2026-10-08：无需求表时 fileId 为空，跳过（source_assign_id 留空）
      String sourceAssignId = assignId;
      if (StringUtils.isEmpty(sourceAssignId) && StringUtils.isNotEmpty(fileId))
      {
          FileAssign query = new FileAssign();
          query.setFileId(fileId);
          query.setAssignLevel(LEVEL_GROUP);
          query.setGroupCode(group.getCode());
          java.util.List<FileAssign> groups = fileAssignMapper.selectFileAssignList(query);
          if (groups != null && !groups.isEmpty())
          {
              sourceAssignId = groups.get(0).getAssignId();
          }
      }
      log.info("[DevTask]   来源派发记录 sourceAssignId={} 已派工序={}", sourceAssignId, dispatched);

      java.util.List<String> done = new java.util.ArrayList<>();
      /*
       * 2026-09-30 修：**一条线只有一个任务**（串行派发后必须复用）。
       *
       * 原来这里无条件 nextId()、末尾无条件 insert —— 那适合「一次派完整条线」。
       * 改成串行派发（一次一道）之后，工业化开发支线派四道就会攒出四个任务，
       * 「待我验收」里一行变四行，工序这个概念也就白设了。
       *
       * 现在先找这条线已有的任务：找到就复用（把新工序挂上去），没有才新建。
       */
      SysDevTask existTask = findTaskByLine(effectiveProjectId, sourceAssignId, lineType);
      Long taskId = existTask != null ? existTask.getTaskId() : IdUtil.getSnowflake().nextId();

      /*
       * 阶段 1 补（2026-10-14）：去重口径与任务口径对齐。
       *
       * 上面 dispatched 是按**入口表**查的（selectAllProcessCodes(fileId, ...)），
       * 而任务自阶段 1 起按**项目**复用：从项目下另一张表进来时查不到主表的工序记录，
       * 同一道工序会被重复派到同一个任务上。
       *
       * 后果：advanceTaskIfProcessesDone 拿「已完结数 >= 支线工序数」判定，
       * 系统线只有 1 道 sys_dev，任务下却有 N 条 —— 任一条验收通过
       * 就到达 1 >= 1，任务被自动结单，其余工序因「支线已结单」再派不出去。
       *
       * 所以复用任务时，把它名下本支线已有的工序编码一并算作「已派」。
       * 工业化线 / 数据线入口表即唯一表，此处为无操作，行为不变。
       */
      /*
       * 2026-10-15（阶段 4.5）：拆成两个集合，语义不同 ——
       *
       *   dispatched    ：【**本表**】在这条支线已有工序 → 拒派（真重复）
       *   taskDispatched：【**任务下**】已有工序（可能是同项目别的表承载的）
       *                   → 允许加入，但不重复建工序（「共享工序」语义）
       *
       * 为何要拆：多表派发后，同一道工序只挂主表。
       * 项目下新增表 D 要加入时，任务下已有 sys_dev（甲表承载）——
       * 若沿用单一集合，D 会被当作「重复派」拒掉，而它实际只是**建立关联**。
       */
      java.util.Set<String> taskDispatched = new java.util.HashSet<>();
      if (existTask != null)
      {
          java.util.List<FileDevProcess> existProcesses =
                  fileDevProcessMapper.selectByTaskId(existTask.getTaskId());
          if (existProcesses != null)
          {
              for (FileDevProcess ep : existProcesses)
              {
                  if (lineType.equals(ep.getLineType()) && StringUtils.isNotEmpty(ep.getProcessCode()))
                  {
                      taskDispatched.add(ep.getProcessCode());
                  }
              }
          }
      }
      java.util.List<FileDevProcess> newProcesses = new java.util.ArrayList<>();
      int processCount = 0;
      Long soleDevUserId = null;
      String soleDevUserName = null;
      String soleDevNickName = null;
      java.util.Date latestExpect = null;

      for (java.util.Map<String, Object> item : items)
      {
          String processCode = item.get("processCode") == null ? null : String.valueOf(item.get("processCode"));
          Long devUserId = toLong(item.get("devUserId"));
          if (StringUtils.isEmpty(processCode))
          {
              return AjaxResult.error("有一道工序没填工序编码");
          }
          if (devUserId == null)
          {
              return AjaxResult.error("请为每一道工序选择开发人员");
          }
          if (dispatched.contains(processCode))
          {
              return AjaxResult.error("工序「" + processCode + "」已经派过人了，如需更换请用对应操作");
          }
          // 工序定义必须存在 —— 防止前端传来不在清单里的编码
          DevLineEnum.ProcessDef def = findProcess(line, processCode);
          if (def == null)
          {
              return AjaxResult.error("支线「" + line.getLabel() + "」里没有工序：" + processCode);
          }
          SysUser dev = sysUserMapper.selectUserById(devUserId);
          if (dev == null)
          {
              return AjaxResult.error("开发人员不存在");
          }
          if (!"0".equals(dev.getStatus()))
          {
              return AjaxResult.error("开发人员「" + dev.getNickName() + "」已停用");
          }

          /*
           * 阶段 4.5（2026-10-15）：任务下已有这道工序（同项目别的表承载）
           * → 只建立**文件关联**，不重复建工序。
           *
           * 为何安全：到达这里说明 ownDispatched（本表已派）未命中 ——
           * 所以 taskDispatched 命中必然是「别的表承载的」，不是本表重复。
           * 关联由调用方（复用分支的 insertTaskFile）写入。
           * 工业化线 / 数据线单表，taskDispatched 与 dispatched 等价，不会走到这里。
           */
          if (taskDispatched.contains(processCode))
          {
              dispatched.add(processCode);
              done.add(processLabel(def, line) + "（沿用已有工序）");
              continue;
          }

          // ── S3.5 第 2 项：这里**不再**为每道工序建一个任务，只收集工序，
          //    循环外统一建任务再批量挂上去（工序的状态流转沿用第一阶段那套，不动）
          FileDevProcess process = new FileDevProcess();
          process.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
          process.setFileId(fileId);
          process.setTaskId(taskId);
          process.setLineType(lineType);
          process.setProcessCode(def.getCode());
          process.setProcessName(def.getName());
          process.setSeqNo(seqOf(line, processCode));
          process.setNeedAttach(def.isNeedAttach() ? "1" : "0");
          process.setStatus(PROCESS_NOT_STARTED);
          process.setDevUserId(dev.getUserId());
          process.setDevUserName(dev.getUserName());
          process.setCreateBy(SecurityUtils.getUsername());
          newProcesses.add(process);

          // 任务级的负责人：只有一道工序时才填得上；多道工序各有各的人，
          // 就以工序为准，任务的 develop_user_id 留空（前端显示「多人」）。
          processCount++;
          soleDevUserId = dev.getUserId();
          soleDevUserName = dev.getUserName();
          soleDevNickName = dev.getNickName();
          java.util.Date expect = parseDate(item.get("expectFinishTime"));
          if (expect != null && (latestExpect == null || expect.after(latestExpect)))
          {
              latestExpect = expect;
          }

          dispatched.add(processCode);
          done.add(processLabel(def, line) + " → " + dev.getNickName());
      }

      if (existTask != null)
      {
          /*
           * 复用已有任务：只更新「期望完成时间」（取更晚的那个，它是整条线交付的最后期限）。
           * 编号、创建时间、派发人都不动 —— 任务本来就是早先建的。
           *
           * 再防一手：万一它已经被结单（历史误判留下的 40），现在又要往它下面挂新工序，
           * 就把它重新打开。
           */
          SysDevTask upd = new SysDevTask();
          upd.setTaskId(taskId);
          if (latestExpect != null
                  && (existTask.getExpectFinishTime() == null
                      || latestExpect.after(existTask.getExpectFinishTime())))
          {
              upd.setExpectFinishTime(latestExpect);
          }
          if (TASK_CLOSED.equals(existTask.getTaskStatus()))
          {
              upd.setTaskStatus(TASK_DOING);
              log.warn("[DevTask] 任务 {} 已结单，因追加新工序重新打开", existTask.getTaskNo());
          }
          /*
           * 阶段 1（2026-10-14）：项目关联键也补一次 —— 只在任务当前为空、
           * 且本次算出了项目时才写。两种情形需要它：
           *   1. 老任务是项目机制之前建的（project_id 为 NULL），现在被项目接管；
           *   2. 从项目下新增的表进来、复用了已有任务。
           * 不覆盖已有值：一个项目一个任务成立时两边必然相同；不同反而是异常，
           * 静默改掉会掩盖问题，留原值更容易被发现。
           */
          if (StringUtils.isNotEmpty(effectiveProjectId)
                  && StringUtils.isEmpty(existTask.getProjectId()))
          {
              upd.setProjectId(effectiveProjectId);
          }
          upd.setUpdateBy(SecurityUtils.getUsername());
          sysDevTaskMapper.updateSysDevTask(upd);
          // C-d：复用已有任务时也要把本次的表补进关联（可能是项目下新增的表；
          // insertTaskFile 幂等，重复的不会插）
          for (String fid : targetFileIds)
          {
              sysDevTaskMapper.insertTaskFile(existTask.getTaskId(), fid, SecurityUtils.getUsername());
          }
          // 阶段 4.5（2026-10-15）：newProcesses 可能为空 —— 本次工序全由任务下
          // 别的表承载（只建关联、不新建工序）。
          // batchInsertFileDevProcess 用的是 <foreach>，空列表会生成非法 SQL，必须跳过。
          if (!newProcesses.isEmpty())
          {
              fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
          }
          log.info("[DevTask]   已派（追加到已有任务 {}）新建 {} 道工序：{}",
                  existTask.getTaskNo(), newProcesses.size(), String.join("；", done));
          return AjaxResult.success("已派发：" + String.join("；", done));
      }

      // 这条线还没有任务 → 新建（原逻辑）
      String taskNo = buildNextTaskNo(category, lineType);   // 分类→前缀（箱盒贴 QS，其余 DS）；工业化线 IN
      SysDevTask task = new SysDevTask();
      task.setTaskId(taskId);
      task.setTaskNo(taskNo);
      // C-b（2026-10-13）：系统线带项目名时用它快照；否则沿用旧口径（回退文件名）
      /*
       * 2026-10-15 修：**非系统线不读 sys_file.project_name**。
       *
       * 那是系统线**专属**字段（口径：「项目名称只在系统组派发环节使用」）。
       * 同一张表先走系统线（派发时把 project_name 写进 sys_file）、
       * 后走工业化线时，旧逻辑会读到系统线那个项目名，
       * 于是工业化任务的「需求」列显示的是项目名而不是文件名。
       *
       * 实测：REQ-20261014-0004 先派系统线（写入「D2.5验证」），
       * 再派工业化线 → IN261015-01 的 project_name 被写成「D2.5验证」。
       */
      task.setProjectName(resolveTaskProjectName(line, fileId, effectiveProjectName));
      // 阶段 1（2026-10-14）：项目关联键。非系统线恒为 null（effectiveProjectId
      // 只在上面 `SYSTEM == line` 的块里赋值），工业化线 / 数据线行为一字不变。
      task.setProjectId(effectiveProjectId);
      task.setGroupCode(group.getCode());
      task.setLineType(lineType);
      task.setTaskStatus(TASK_DOING);          // 派人即开工
      // 期望完成时间取各工序里最晚的那个：它是整条线交付的最后期限
      task.setExpectFinishTime(latestExpect);
      if (processCount == 1)
      {
          // 单工序：任务上直接记这个人，列表里不必空着
          task.setDevelopUserId(soleDevUserId);
          task.setDevelopUserName(soleDevUserName);
          task.setDevelopUserNickName(soleDevNickName);
      }
      task.setOrderTime(DateUtils.getNowDate());
      // 项目类型 / 分类（2026-09-30）：项目类型只落库；分类还决定编号前缀（见 buildNextTaskNo）
      task.setProjectType(projectType);
      task.setCategory(category);
      // 施工单号（2026-09-30）：手工录入、**可选**，目前不做任何校验，原样落到 order_no
      task.setOrderNo(orderNo);
      task.setSourceFileId(fileId);
      task.setSourceAssignId(sourceAssignId);
      task.setRemark(remark);
      task.setCreateBy(SecurityUtils.getUsername());
      sysDevTaskMapper.insertSysDevTask(task);
      /*
       * C-c（2026-10-13）：写「任务↔需求表」关联。
       *
       * 三条线**统一**走这里 —— 工业化线 / 数据线写 1 条，与改动前等价；
       * 系统线将来按项目写 N 条（C-d 扩展此处）。
       * 无需求表的临时任务（fileId 为空）不写，那种任务本就不该有关联。
       */
      if (StringUtils.isNotEmpty(fileId))
      {
          for (String fid : targetFileIds)
          {
              sysDevTaskMapper.insertTaskFile(task.getTaskId(), fid, task.getCreateBy());
          }
      }
      // 阶段 4.5（2026-10-15）：防空 —— 同复用分支（<foreach> 不接受空列表）
      if (!newProcesses.isEmpty())
      {
          fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
      }
      log.info("[DevTask]   已派：任务 {}（{}）共 {} 道工序：{}",
              taskNo, lineType, newProcesses.size(), String.join("；", done));

      return AjaxResult.success("已派发：" + String.join("；", done));
  }

  @Override
  public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> listPendingDispatch(String groupCode)
  {
      java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> all = new java.util.ArrayList<>();
      for (DevGroupEnum g : DevGroupEnum.values())
      {
          /*
           * 2026-10-15：**不再跳过数据组**。
           *
           * 数据组是自助式（requiresStaff=false），本来不进「待派人」；
           * 但待分派页现在要把它单列一块做监看 —— 没有这一查，
           * 前端第三块永远为空。
           *
           * ⚠ **实际可见性**：本接口的入口是 `assign:staff`
           * （`SysDevTaskController:234`），而 `data_leader` 在权限体系里
           * 是**闲置角色**（实测 0 条菜单）—— 所以目前**只有管理员**拿到数据组的行，
           * 其余角色被下面的 hasRole 过滤掉（返回空集，不报错）。
           * 这一块的定位是「让管理员做全局监看」。
           *
           * 若今后要让数据组的人自己看到，需同时授 `assign:staff`
           * （否则过不了接口入口的 @PreAuthorize）。
           */
          if (StringUtils.isNotEmpty(groupCode) && !groupCode.equals(g.getCode()))
          {
              continue;
          }
          // 权限：本组的派发人员（或管理员）
          if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(g.getDispatcherRole()))
          {
              continue;
          }
          all.addAll(sysDevTaskMapper.selectPendingDispatchFiles(g.getCode()));
      }
      log.info("[DevTask] listPendingDispatch groupCode={} → {} 条", groupCode, all.size());
      return all;
  }

  @Override
      /**
     * 我的任务（S3.5 第 2 项 / 2026-09-22）：按**工序负责人**筛，附带工序清单。
     */
    public java.util.List<SysDevTask> listMyDevTasks(String tab)
    {
        Long me = SecurityUtils.getUserId();
        if (me == null)
        {
            return new java.util.ArrayList<>();
        }
        String processStatus = null;
        String statusIn = null;
        if ("0".equals(tab))
        {
            processStatus = PROCESS_NOT_STARTED;
            statusIn = TASK_DOING;
        }
        else if ("1".equals(tab))
        {
            processStatus = "1";
            statusIn = TASK_DOING;
        }
        else if ("2".equals(tab))
        {
            statusIn = "40";
        }
        java.util.List<SysDevTask> tasks = sysDevTaskMapper.selectMyTasksByProcess(me, processStatus, statusIn);
        for (SysDevTask t : tasks)
        {
            t.setProcesses(fileDevProcessMapper.selectByTaskId(t.getTaskId()));
        }
        return tasks;
    }

public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword)
    {
        return sysDevTaskMapper.searchDispatchableFiles(keyword);
    }

    @Override
    public java.util.List<SysDevTask> listPendingUpperVerify()
  {
      /*
       * 2026-09-29：原先是「只有开发组派发组长（或管理员）能看」。
       * 去掉开发组层后，改为「各组派发人员看**本组**的待验收任务」——
       * 系统组派发人员看系统线的，工业化组看工业化线的，互相不串。
       */
      boolean admin = SecurityUtils.isAdmin();
      java.util.List<String> myGroups = new java.util.ArrayList<>();
      for (DevGroupEnum group : DevGroupEnum.values())
      {
          if (!group.requiresStaff())
          {
              continue;   // 数据组自助式，没有「待验收」这回事
          }
          if (admin || SecurityUtils.hasRole(group.getDispatcherRole()))
          {
              myGroups.add(group.getCode());
          }
      }
      if (myGroups.isEmpty())
      {
          return new java.util.ArrayList<>();
      }
      java.util.List<SysDevTask> tasks = sysDevTaskMapper.selectPendingUpperVerifyTasks(myGroups);
      /*
       * 带上工序明细（2026-09-28）。
       *
       * 派发人员要能展开任务看到每一道工序：下载附件逐个比对，以及
       * 决定哪些工序该作废（强行关闭时）。一个任务通常只有几道工序，
       * 一次查完比让前端按行懒加载省事。写法与 listMyDevTasks 的装配保持一致。
       *
       * 2026-10-08：顺带算 lineAllDone（这条支线是不是全部完结）。
       * 判据不能只看上面这批工序 —— 没派过的工序压根不在表里，
       * 只派了一道并做完的工业化·开发线会被误判成「已全部验收通过」，
       * 关闭它时给的提示就反了。
       */
      for (SysDevTask t : tasks)
      {
          List<FileDevProcess> ps = fileDevProcessMapper.selectByTaskId(t.getTaskId());
          t.setProcesses(ps);
          t.setLineAllDone(isLineAllDone(t.getLineType(), ps));
      }
      return tasks;
  }

  /**
   * 某条支线是不是**全部工序都已完结**（2026-10-08）。
   * <p>
   * 以支线定义（{@link DevLineEnum}）为准逐道比对：**没有记录的工序算未完成** ——
   * 这正是上面说的坑。完结的口径与 selectFinishedProcessCodes 一致：
   * '2' 验收通过 / '9' 已作废（作废是终态，不该把后面的活卡死）。
   * <p>
   * 支线编码认不出来时返回 null —— 前端拿不到标记会退回原来的行内判定，
   * 不至于因为取不到定义就报错。
   *
   * @param lineType  支线编码
   * @param processes 该任务下已有的工序
   */
  private Boolean isLineAllDone(String lineType, List<FileDevProcess> processes)
  {
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return null;
      }
      java.util.Set<String> done = new java.util.HashSet<>();
      if (processes != null)
      {
          for (FileDevProcess p : processes)
          {
              String st = p.getStatus();
              if ("2".equals(st) || "9".equals(st))
              {
                  done.add(p.getProcessCode());
              }
          }
      }
      for (DevLineEnum.ProcessDef def : line.getProcesses())
      {
          if (!done.contains(def.getCode()))
          {
              return Boolean.FALSE;
          }
      }
      return Boolean.TRUE;
  }


      /**
     * 工序级换人（S3.5 第 2 项 / 2026-09-22）。
     * <p>
     * 换的是**这一道工序的开发人员**，同任务下其它工序不受影响
     * （线级换人是 T13 的 reassignReqStaff，那是整条线一起换）。
     * <p>
     * 只允许换**还没开始**的工序：已经提交待验收('1')或已验收('2')的，
     * 背后挂着附件与验收记录，直接换人会让那些记录对不上人 —— 先退回再换。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reassignProcess(String processId, Long devUserId, String remark)
    {
        if (StringUtils.isEmpty(processId) || devUserId == null)
        {
            return AjaxResult.error("缺少工序或开发人员");
        }
        FileDevProcess process = fileDevProcessMapper.selectByProcessId(processId);
        if (process == null)
        {
            return AjaxResult.error("工序不存在");
        }
        if (!PROCESS_NOT_STARTED.equals(process.getStatus()))
        {
            return AjaxResult.error("这道工序已经提交或验收过了，先退回再换人");
        }
        // 权限：该工序所属组的派发人员（或管理员）
        DevLineEnum line = DevLineEnum.of(process.getLineType());
        if (line == null)
        {
            return AjaxResult.error("工序的支线无效：" + process.getLineType());
        }
        DevGroupEnum group = groupOfLine(line);
        if (group == null
                || (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole())))
        {
            return AjaxResult.error("你不是这条线的派发人员，不能换人");
        }
        SysUser dev = sysUserMapper.selectUserById(devUserId);
        if (dev == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(dev.getStatus()))
        {
            return AjaxResult.error("开发人员「" + dev.getNickName() + "」已停用");
        }
        int rows = fileDevProcessMapper.reassignProcessDevUser(processId, dev.getUserId(), dev.getUserName());
        if (rows == 0)
        {
            // where 带 status='0'，走到这里说明并发下状态已被改过
            return AjaxResult.error("换人失败：工序状态已变化，请刷新后重试");
        }
        log.info("[DevTask] 工序换人：processId={} {} → {}（{}）",
                processId, process.getDevUserName(), dev.getUserName(), remark);
        return AjaxResult.success("已把「" + process.getProcessName() + "」改派给 " + dev.getNickName());
    }

    /** 由支线找组（与第一阶段同一套口径） */
  private DevGroupEnum groupOfLine(DevLineEnum line)
  {
      return line == null ? null : DevGroupEnum.ofMemberRole(line.getRoleKey());
  }

  /** 在支线的工序清单里按编码找定义 */
  private DevLineEnum.ProcessDef findProcess(DevLineEnum line, String processCode)
  {
      for (DevLineEnum.ProcessDef def : line.getProcesses())
      {
          if (def.getCode().equals(processCode))
          {
              return def;
          }
      }
      return null;
  }

  /** 工序在清单里的序号（从 1 开始） */
  private int seqOf(DevLineEnum line, String processCode)
  {
      int i = 1;
      for (DevLineEnum.ProcessDef def : line.getProcesses())
      {
          if (def.getCode().equals(processCode))
          {
              return i;
          }
          i++;
      }
      return i;
  }

  /**
   * 取「**覆盖该文件的任务**」下的工序记录（阶段 3 / 2026-10-15）。
   * <p>
   * 用途：多表项目里工序只挂主表（甲），其余表（乙/丙）只经
   * {@code sys_dev_task_file} 关联 —— 派发页若只按 {@code file_id} 查，
   * 乙 会把「已派」显示成「待派发」。
   * <p>
   * 调用方必须把它与**文件视角取并集**，不能单独使用：
   * 返工行（{@code reworkLine}）的 {@code task_id} 为空，不在这里。
   * <p>
   * 找任务的查询走 {@code selectSysDevTaskList} 的 {@code sourceFileId} 条件，
   * 那个条件在 C-c 已改成查中间表（不是 {@code sys_dev_task.source_file_id}），
   * 所以能命中「乙在该任务里」的情形。
   * <p>
   * 返回 {@code null} 的三种情形（调用方据此只看文件视角）：
   * <ul>
   *   <li>{@code fileId} 或 {@code lineType} 为空；</li>
   *   <li>该文件不属于任何任务（数据组自助线、临时建任务）；</li>
   *   <li>任务下没有工序记录。</li>
   * </ul>
   *
   * @param fileId   需求表 ID
   * @param lineType 支线编码
   * @return 该任务下的工序；无任务关联时返回 {@code null}
   */
  private java.util.List<FileDevProcess> resolveTaskScopedProcesses(String fileId, String lineType)
  {
      if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(lineType))
      {
          return null;
      }
      SysDevTask q = new SysDevTask();
      q.setSourceFileId(fileId);
      q.setLineType(lineType);
      java.util.List<SysDevTask> tasks = sysDevTaskMapper.selectSysDevTaskList(q);
      if (tasks == null || tasks.isEmpty())
      {
          return null;
      }
      /*
       * 同支线同文件理论上只有一个任务（阶段 1 的「一个项目一个任务」保证）。
       * 万一有历史脏数据多条，取第一条 —— 与 selectSysDevTaskList 的默认排序一致，
       * 不额外做「任务号最小」的挑选（那是 findTaskByLine 的职责，用于建任务时）。
       */
      java.util.List<FileDevProcess> rows =
              fileDevProcessMapper.selectByTaskId(tasks.get(0).getTaskId());
      if (rows == null || rows.isEmpty())
      {
          return null;
      }
      return rows;
  }

  /**
   * 工序显示名（提示文案用）。
   * <p>
   * {@code sys_dev}（系统线那道工序）的 {@code name} 在 {@code DevLineEnum} 里是空串
   * —— 系统线只有一道工序，定义时未给名字。直接用 {@code def.getName()} 会让提示
   * 变成「已派发：（沿用已有工序）」、「 → 开发_系统组」，缺主体。
   * 空名时回退到支线名。
   */
  private String processLabel(DevLineEnum.ProcessDef def, DevLineEnum line)
  {
      String n = def == null ? null : def.getName();
      if (StringUtils.isNotEmpty(n))
      {
          return n;
      }
      return line == null ? (def == null ? null : def.getCode()) : line.getLabel();
  }

  /**
   * 任务上要落的名称（2026-10-15 重构，取代原 {@code projectNameOf}）。
   * <p>
   * 两条口径：
   * <ul>
   *   <li><b>系统线</b>：项目名优先（本次算出的 → {@code sys_file.project_name}），
   *       都没有才回退文件名。{@code project_name} 就是这个线的字段。</li>
   *   <li><b>非系统线</b>（工业化 / 数据组）：<b>一律用文件名</b>。
   *       {@code sys_file.project_name} 对它们无意义，读它会把系统线的项目名串进来。</li>
   * </ul>
   * 无需求表的临时建任务（{@code fileId} 为空）返回 null。
   */
  private String resolveTaskProjectName(DevLineEnum line, String fileId, String effectiveProjectName)
  {
      if (StringUtils.isNotEmpty(effectiveProjectName))
      {
          return effectiveProjectName;
      }
      if (StringUtils.isEmpty(fileId))
      {
          return null;
      }
      try
      {
          FileManage fm = fileManageMapper.selectFileManageById(fileId);
          if (fm == null)
          {
              return null;
          }
          if (DevLineEnum.SYSTEM == line)
          {
              String pn = fm.getProjectName();
              return StringUtils.isNotEmpty(pn) ? pn : fm.getFileName();
          }
          // 非系统线：不读 project_name
          return fm.getFileName();
      }
      catch (Exception e)
      {
          // 不抛：任务名取不到不该阻断派发；但要留线索便于排查
          log.warn("[DevTask] 解析任务名称失败，回落为 null：fileId={} 支线={}", fileId, line, e);
          return null;
      }
  }

  /** 状态中文名（报错文案用） */
    private String statusLabel(String status)
    {
        if (TASK_PENDING.equals(status)) return "待派发";
        if (TASK_DOING.equals(status)) return "进行中";
        if (TASK_TO_CLOSE.equals(status)) return "待结单";
        if (TASK_CLOSED.equals(status)) return "已结单";
        return status;
    }

    /** 当前登录用户（调试日志用） */
    private String curUser()
    {
        try
        {
            return SecurityUtils.getUsername() + "/" + nick();
        }
        catch (Exception e)
        {
            return "<未登录>";
        }
    }

    private String nick()
    {
        try
        {
            SysUser u = SecurityUtils.getLoginUser().getUser();
            return u == null || StringUtils.isEmpty(u.getNickName())
                    ? SecurityUtils.getUsername() : u.getNickName();
        }
        catch (Exception e)
        {
            return SecurityUtils.getUsername();
        }
    }
}
