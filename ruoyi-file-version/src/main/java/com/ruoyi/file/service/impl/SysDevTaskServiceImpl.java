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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ruoyi.common.core.text.Convert.toLong;
import static com.ruoyi.common.utils.DateUtils.parseDate;

/**
 * 开发任务服务实现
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

    /** 工业化线的任务前缀 */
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

  /** 需求收口服务：任务关闭时逐张推进需求状态 */
  @Autowired
  private com.ruoyi.file.service.IFileAssignService fileAssignService;

  /** 需求级操作日志（强行关闭时留痕） */
  @Autowired
  private com.ruoyi.file.service.IFileOperLogService fileOperLogService;

  /** 需求条目：派发任务时按项目聚合，用于生成任务书 */
  @Autowired
  private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

  /** 软件开发任务文档生成 */
  @Autowired
  private com.ruoyi.file.service.ISoftwareTaskDocService softwareTaskDocService;

  /** 项目实体：系统线派发时解析 / 新建项目 */
  @Autowired
  private com.ruoyi.file.service.ISysProjectService sysProjectService;

  /** 派发级记录（查组级那条，作为 source_assign_id） */
  private static final String LEVEL_GROUP = "group";

  /** 工序记录初始状态：未开始 */
  private static final String PROCESS_NOT_STARTED = "0";

  /** 工序完结状态：'2' 验收通过；'9' 已作废 */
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
     * 删除工业化线的任务：物理删掉任务下的工序，再软删任务本身，使该支线回到「待派发」。
     * 工序记录会让该支线仍算「已派」，故必须一并删除。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult deleteAndRedispatch(String fileId, String lineType)
    {
        if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(lineType))
        {
            return AjaxResult.error("缺少参数：fileId / lineType");
        }
        // 按「一条线一个任务」反查未结单的任务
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
     * 找某条线已有的任务：一条线对应一个任务。
     * <p>
     * 传了 projectId（系统线）时按 {@code project_id + lineType} 找；未传时按
     * {@code sourceAssignId + lineType} 找。命中多条时取任务号最小的那条。
     *
     * @param projectId      项目 ID；非空时按它找（仅系统线会传）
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
          // 系统线：按项目定位
          q.setProjectId(projectId);
      }
      else
      {
          // 工业化线 / 数据组线：按来源派发记录定位；为空时视为需新建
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
  public Map<String, Object> listAllForAdmin(Integer pageNum, Integer pageSize, String keyword,
                                             java.util.List<String> groupCodes)
  {
      boolean admin = SecurityUtils.isAdmin();

      /*
       * 可见范围：管理员看全部；其余人只看本组线路。
       * groupCodes 由前端传入，但不能采信 —— 必须在服务端用角色重新圈定允许的组，
       * 否则系统组人员传 industrial 就能看到工业化线。
       */
      java.util.List<String> scopeGroups = new java.util.ArrayList<>();
      if (!admin)
      {
          for (DevGroupEnum g : new DevGroupEnum[]{DevGroupEnum.SYSTEM, DevGroupEnum.INDUSTRIAL})
          {
              if (SecurityUtils.hasRole(g.getDispatcherRole()))
              {
                  scopeGroups.add(g.getCode());
              }
          }
          if (scopeGroups.isEmpty())
          {
              log.warn("[DevTask] 既非管理员也非派发人员，拒绝访问任务视图：{}", curUser());
              return null;
          }
          // 显式指定的组必须落在允许范围内
          if (groupCodes != null && !groupCodes.isEmpty())
          {
              java.util.List<String> requested = new java.util.ArrayList<>();
              for (String gc : groupCodes)
              {
                  if (gc != null && !gc.trim().isEmpty())
                  {
                      requested.add(gc.trim());
                  }
              }
              if (!requested.isEmpty())
              {
                  if (!scopeGroups.containsAll(requested))
                  {
                      log.warn("[DevTask] 请求越权的组 {}，允许范围 {}，已拒绝：{}",
                              requested, scopeGroups, curUser());
                      return null;
                  }
                  scopeGroups = requested;
              }
          }
      }

      int page = (pageNum == null || pageNum < 1) ? 1 : pageNum;
      int size = (pageSize == null || pageSize < 1) ? 50 : pageSize;

      Map<String, Object> result = new java.util.LinkedHashMap<>();

      // 查询条件：关键字跨列匹配；默认按任务编号倒序（新任务在前）
      String kw = (keyword == null) ? null : keyword.trim();
      SysDevTask query = new SysDevTask();
      if (kw != null && !kw.isEmpty())
      {
          query.getParams().put("keyword", kw);
      }
      // 管理员不限制组；派发人员按本组线路过滤
      if (!admin)
      {
          query.getParams().put("groupCodes", scopeGroups);
      }

      // 总数与当页各查一次，不用分页插件
      long total = sysDevTaskMapper.countTasksForAdmin(query);
      query.getParams().put("offset", (page - 1) * size);
      query.getParams().put("limit", size);
      java.util.List<SysDevTask> tasks = sysDevTaskMapper.selectTaskPageForAdmin(query);
      if (tasks == null)
      {
          tasks = new java.util.ArrayList<>();
      }

      /*
       * 工序只取当页任务的：一次按 task_id 批量取回再分发。
       * 不走「逐任务查询」：任务可达数千条，逐条查会产生同等次数的数据库往返。
       */
      java.util.List<Long> taskIds = new java.util.ArrayList<>();
      for (SysDevTask t : tasks)
      {
          if (t.getTaskId() != null)
          {
              taskIds.add(t.getTaskId());
          }
      }
      Map<Long, java.util.List<FileDevProcess>> byTask = new java.util.HashMap<>();
      if (!taskIds.isEmpty())
      {
          java.util.List<FileDevProcess> procs = fileDevProcessMapper.selectProcessesByTaskIds(taskIds);
          if (procs != null)
          {
              for (FileDevProcess p : procs)
              {
                  if (p.getTaskId() != null)
                  {
                      byTask.computeIfAbsent(p.getTaskId(), k -> new java.util.ArrayList<>()).add(p);
                  }
              }
          }
      }
      for (SysDevTask t : tasks)
      {
          // 无工序的任务给空列表，避免前端对 null 与 [] 两种形态分别处理
          t.setProcesses(byTask.getOrDefault(t.getTaskId(), new java.util.ArrayList<>()));
      }
      result.put("tasks", tasks);
      result.put("total", total);
      result.put("pageNum", page);
      result.put("pageSize", size);
      result.put("hasMore", (long) page * size < total);

      // 数据组的工序：没有任务，只能按 line_type 直接捞；只在第一页回传，避免重复加载
      if (page == 1)
      {
          java.util.List<FileDevProcess> dataPros = fileDevProcessMapper.selectDataLineProcesses();
          result.put("dataProcesses", dataPros == null ? new java.util.ArrayList<>() : dataPros);
      }

      log.debug("[DevTask] 任务视图：第 {} 页 / 每页 {}，关键字=[{}]，本页 {}/{} 条，数据组工序={}",
              page, size, kw == null ? "" : kw, tasks.size(), total, page == 1 ? "已带" : "略");
      return result;
  }

  @Override
  public List<Map<String, Object>> listProcessDefs(String fileId, String lineType)
  {
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return new java.util.ArrayList<>();
      }
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      java.util.Set<String> finished = new java.util.HashSet<>();

      // 任务视角的工序记录：用于补充文件视角（多表项目里工序只挂主表）；无任务关联时为 null
      java.util.List<FileDevProcess> scopedRecords = resolveTaskScopedProcesses(fileId, lineType);
      /*
       * 该支线是否已结单：本需求 + 本支线存在 '40' 任务 → 整条线不可再派。
       * 只卡 '40'，进行中('20')的任务仍需继续派后续工序。
       */
      boolean lineClosed = false;
      if (StringUtils.isNotEmpty(fileId))
      {
          // 文件视角：只要有过工序记录就算已派（含已完成 '2'），不看是否在办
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
       * 工序明细记录，按 processCode 索引：先取文件视角的全部记录，
       * 再用任务视角补充文件视角没有的 code（冲突时以文件视角为准）。
       */
      Map<String, FileDevProcess> recordByCode = new java.util.HashMap<>();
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

      List<DevLineEnum.ProcessDef> defs = line.getProcesses();
      List<Map<String, Object>> rows = new java.util.ArrayList<>();
      for (int i = 0; i < defs.size(); i++)
      {
          DevLineEnum.ProcessDef def = defs.get(i);
          boolean isDispatched = dispatched.contains(def.getCode());
          boolean isFinished = finished.contains(def.getCode());
          // 可派判定：无需求表时全部可派；有需求表时要求未派过且前序工序均已完结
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
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("processCode", def.getCode());
          row.put("processName", def.getName());
          row.put("needAttach", def.isNeedAttach() ? "1" : "0");
          row.put("dispatched", isDispatched);
          // 已完结标记：前端据此显示「已完成」而非「已派」
          row.put("finished", isFinished);
          row.put("dispatchable", dispatchable);
          // 明细表字段：无记录时均为 null，前端显示 --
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
     * 仅预演，不占号。
     */
    private String buildNextTaskNo(String category, String lineType)
    {
        // 前缀优先级：工业化线 → IN；其余按分类 QS / DS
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
                    // 序号无法解析时按 1 处理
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
            // 完成：未完结的工序一并置为 '2' 已完成，再关闭任务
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
            // 强行关闭：未完结（0/1）的工序一并置为 '9' 已作废，已完成的（'2'）不动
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

        // 任务关联的全部需求表：收口与日志逐张处理
        java.util.List<String> closeFileIds = resolveTaskFileIds(taskId, exist.getSourceFileId());

        if (affected > 0)
        {
            writeCloseLog(exist, closeFileIds, affected, remark, finishAll);
        }

        // 需求收口：逐张调 IFileAssignService.tryFinish；未满足条件的表返回 null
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
     * 任务关联的需求表 ID 列表。
     * <p>
     * 取中间表 {@code sys_dev_task_file}；为空时回退为单个 {@code sourceFileId}。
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
     * 关闭任务时逐张写需求级操作记录。
     * <p>
     * finishAll → 「已完成，N 道工序一并标记完成」；强行关闭 → 「被强行关闭，N 道未完成工序终止」。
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
      派发层 → 任务
     ================================================================ */

  @Override
  @Transactional(rollbackFor = Exception.class)
    // 并发派发可能算出同一编号，故以 synchronized 串行化
  public synchronized AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
                                  String projectType, String category, String orderNo,
                                  String projectName,
                                  java.util.List<String> fileIds,
                                  java.util.List<java.util.Map<String, Object>> items, String remark)
  {
      log.info("[DevTask] 按工序派人：fileId={} lineType={} projectType={} category={} orderNo={} projectName={} fileIds={} 工序数={} 用户={}",
              fileId, lineType, projectType, category, orderNo, projectName,
              fileIds, items == null ? 0 : items.size(), curUser());
      if (StringUtils.isEmpty(lineType))
      {
          return AjaxResult.error("支线不能为空");
      }
      // fileId 允许为空（无需求表直接建任务），此时 source_file_id 为 NULL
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
       * 工业化线二选一：本需求 + 本组另一条支线已有任务（不限状态）时拒绝派发。
       * 无需求表的临时任务跳过此校验。
       */
      if (group == DevGroupEnum.INDUSTRIAL && StringUtils.isNotEmpty(fileId))
      {
          // 本线已有任务时放行，仅拦截「本线未开工而另一条已被选走」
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
       * 本任务要关联的全部需求表：系统线可一次派发项目下多张表，共用同一任务编号；
       * 其余线恒为单表。主文件（第一个）用于 source_file_id 与工序记录的 file_id，
       * 全部表写入中间表 sys_dev_task_file。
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
      // 后续逻辑统一使用主文件（targetFileIds 的第一个）
      if (!targetFileIds.isEmpty())
      {
          fileId = targetFileIds.get(0);
      }
      log.info("[DevTask]   本次关联需求表 {} 张，主文件={}", targetFileIds.size(), fileId);

      // 项目类型 / 分类：非工业化线必填（category 决定编号前缀 QS / DS）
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
       * 项目名称：仅系统线处理。
       * 有同名项目则合并到它，无同名则新建；都没传 → 不涉及项目，任务名称回退文件名。
       */
      String effectiveProjectName = null;
      // 项目 ID 提到方法级：建任务 / 复用任务时都要用；非系统线恒为 null
      String effectiveProjectId = null;
      /* 系统线且项目名非空时，按名称解析或新建项目 */
      if (DevLineEnum.SYSTEM == line && StringUtils.isNotEmpty(fileId)
              && StringUtils.isNotEmpty(projectName))
      {
          SysProject proj = sysProjectService.resolveByName(projectName);
          if (proj != null)
          {
              /*
               * 项目已完成（其下需求表全部 60）时拒绝本次派发。
               * 需要重开请走临时派发（返工），它不经过这里。
               */
              java.util.Map<String, Object> projStatus = sysProjectService.statusOf(proj.getProjectId());
              Object st = projStatus == null ? null : projStatus.get("projectStatus");
              if ("60".equals(st))
              {
                  return AjaxResult.error("项目「" + proj.getProjectName()
                          + "」已完成，不能再派发；如需重开请走临时派发");
              }
              // 目标表已归属其他项目时拒绝整单派发；首次归并（project_id 为空）不受影响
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
              // 逐张回写 project_id（关联键）与 project_name（展示冗余）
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

      // 已派过的工序编码取自工序表；无需求表（fileId 为空）时按空集合处理
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      if (StringUtils.isNotEmpty(fileId))
      {
          // 只要有过工序记录就算已派（含已完成 '2'），用于拦截重复派发
          java.util.List<String> dispatchedCodes = sysDevTaskMapper.selectAllProcessCodes(fileId, lineType);
          if (dispatchedCodes != null)
          {
              dispatched.addAll(dispatchedCodes);
          }
          // 本支线已有 '40' 结单任务 → 拒绝派发（只卡 '40'，进行中仍需继续派工序）
          if (sysDevTaskMapper.countClosedTaskByLine(fileId, lineType) > 0)
          {
              return AjaxResult.error("支线「" + line.getLabel() + "」已经结单，不能再派工序");
          }
      }

      /*
       * 工序串行校验：本次要派的每道工序，其在 DevLineEnum 里前面的工序必须已完结
       * （'2' 验收通过 / '9' 已作废；未派过的工序不算完结）。返工不走这里。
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
      // fileId 为空（无需求表）时不做串行校验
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

      // 取组级来源派发记录作为幂等判据；fileId 为空时留空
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
      // 一条线只有一个任务：找到已有任务则复用（挂上新工序），没有才新建
      SysDevTask existTask = findTaskByLine(effectiveProjectId, sourceAssignId, lineType);
      Long taskId = existTask != null ? existTask.getTaskId() : IdUtil.getSnowflake().nextId();

      /*
       * taskDispatched：任务下本支线「已建过工序」的 (fileId|processCode) 组合。
       * 一次派发会为每张表各建一道同编码工序，故判重必须带 file_id ——
       * 否则同项目追加表时会被误判为「已派过」而漏建工序。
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
                  if (lineType.equals(ep.getLineType()) && StringUtils.isNotEmpty(ep.getProcessCode())
                          && StringUtils.isNotEmpty(ep.getFileId()))
                  {
                      taskDispatched.add(ep.getFileId() + "|" + ep.getProcessCode());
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
           * 每张表各建一道工序：同 task_id / line_type / process_code，仅 file_id 不同。
           * 该表在这条支线上已有这道工序时跳过（同项目追加表时其余表已建过，旧的保留）。
           */
          for (String fid : targetFileIds)
          {
              if (taskDispatched.contains(fid + "|" + processCode))
              {
                  continue;
              }
              FileDevProcess process = new FileDevProcess();
              process.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
              process.setFileId(fid);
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
              taskDispatched.add(fid + "|" + processCode);
          }

          // 任务级负责人：仅单工序时填写，多工序时任务的 develop_user_id 留空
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
           * 复用已有任务：只更新期望完成时间（取更晚的那个，即整条线交付的最后期限）；
           * 任务已结单时，因追加新工序重新打开为进行中。
           */
          SysDevTask upd = new SysDevTask();
          upd.setTaskId(taskId);
          if (latestExpect != null
                  && (existTask.getExpectFinishTime() == null
                      || latestExpect.after(existTask.getExpectFinishTime())))
          {
              upd.setExpectFinishTime(latestExpect);
          }
          boolean reopening = TASK_CLOSED.equals(existTask.getTaskStatus());
          if (reopening)
          {
              upd.setTaskStatus(TASK_DOING);
              log.warn("[DevTask] 任务 {} 已结单，因追加新工序重新打开", existTask.getTaskNo());
          }
          // 任务 project_id 为空且本次算出项目时才补写，不覆盖已有值
          if (StringUtils.isNotEmpty(effectiveProjectId)
                  && StringUtils.isEmpty(existTask.getProjectId()))
          {
              upd.setProjectId(effectiveProjectId);
          }
          upd.setUpdateBy(SecurityUtils.getUsername());
          sysDevTaskMapper.updateSysDevTask(upd);
          // 重开的任务：清掉上次的结单痕迹（updateSysDevTask 的动态 SQL 置不了空）
          if (reopening)
          {
              sysDevTaskMapper.clearCloseTrace(taskId, SecurityUtils.getUsername());
          }
          // 把本次的需求表补进任务关联（insertTaskFile 幂等）
          for (String fid : targetFileIds)
          {
              sysDevTaskMapper.insertTaskFile(existTask.getTaskId(), fid, SecurityUtils.getUsername());
          }
          // newProcesses 为空时跳过批量插入（<foreach> 不接受空列表）
          if (!newProcesses.isEmpty())
          {
              fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
          }
          log.info("[DevTask]   已派（追加到已有任务 {}）新建 {} 道工序：{}",
                  existTask.getTaskNo(), newProcesses.size(), String.join("；", done));
          return AjaxResult.success("已派发：" + String.join("；", done));
      }

      // 该线还没有任务 → 新建
      String taskNo = buildNextTaskNo(category, lineType);   // 分类→前缀（箱盒贴 QS，其余 DS）；工业化线 IN
      SysDevTask task = new SysDevTask();
      task.setTaskId(taskId);
      task.setTaskNo(taskNo);
      // 任务名称：系统线用项目名（无则回退文件名），非系统线只用文件名
      task.setProjectName(resolveTaskProjectName(line, fileId, effectiveProjectName));
      // 项目关联键：非系统线恒为 null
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
      // 项目类型只落库；分类还决定编号前缀（见 buildNextTaskNo）
      task.setProjectType(projectType);
      task.setCategory(category);
      // 施工单号：手工录入、可选，原样落到 order_no
      task.setOrderNo(orderNo);
      task.setSourceFileId(fileId);
      task.setSourceAssignId(sourceAssignId);
      task.setRemark(remark);
      task.setCreateBy(SecurityUtils.getUsername());
      sysDevTaskMapper.insertSysDevTask(task);
      // 写「任务↔需求表」关联；无需求表的临时任务（fileId 为空）不写
      if (StringUtils.isNotEmpty(fileId))
      {
          for (String fid : targetFileIds)
          {
              sysDevTaskMapper.insertTaskFile(task.getTaskId(), fid, task.getCreateBy());
          }
      }
      // 空列表跳过（<foreach> 不接受空列表）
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
          // 数据组（自助式）也一并列出，供管理员全局监看；其余角色按派发人员角色过滤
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
      /** 我的任务：按工序负责人筛选，附带工序清单 */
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

    @Override
    public java.util.Map<String, Object> taskFilesOf(Long taskId)
    {
        if (taskId == null)
        {
            return null;
        }
        SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return null;
        }
        java.util.Map<String, Object> out = new java.util.HashMap<>();
        out.put("taskId", task.getTaskId());
        out.put("taskNo", task.getTaskNo());
        out.put("lineType", task.getLineType());
        out.put("groupCode", task.getGroupCode());
        /*
         * 项目名只给系统线。
         * 非系统线任务的 project_name 存的是文件名（历史口径的回退值），
         * 直接回传会让工业化线界面出现「项目」字样。
         */
        boolean isSystemLine = DevLineEnum.SYSTEM == DevLineEnum.of(task.getLineType());
        out.put("projectName", isSystemLine ? task.getProjectName() : null);
        out.put("files", sysDevTaskMapper.selectTaskFiles(taskId));
        log.info("[DevTask] 任务 {} 关联需求表 {} 张", task.getTaskNo(),
                sysDevTaskMapper.countFilesByTaskId(taskId));
        return out;
    }

public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword)
    {
        return sysDevTaskMapper.searchDispatchableFiles(keyword);
    }

    @Override
    public java.util.List<SysDevTask> listPendingUpperVerify()
  {
      // 各组派发人员看本组的待验收任务；数据组自助式，无待验收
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
      // 装配工序明细，并算出该支线是否已全部完结（lineAllDone）
      for (SysDevTask t : tasks)
      {
          List<FileDevProcess> ps = fileDevProcessMapper.selectByTaskId(t.getTaskId());
          t.setProcesses(ps);
          t.setLineAllDone(isLineAllDone(t.getLineType(), ps));
      }
      return tasks;
  }

  /**
   * 某条支线是否全部工序都已完结。
   * <p>
   * 两条都要满足：
   * <ol>
   *   <li>任务下**每一道工序行**都已完结（一次派发 N 张表会建 N 道同编码工序，
   *       不能只看编码出现过 —— 那样部分完成会被误判为全部完成）；</li>
   *   <li>支线定义的**每道工序编码**都已派出（没派出去的算未完成，
   *       避免工业化线只派前半段就判为完结）。</li>
   * </ol>
   * 完结 = {@code '2'} 验收通过或 {@code '9'} 已作废。
   *
   * @param lineType  支线编码
   * @param processes 该任务下已有的工序
   * @return 支线编码无法识别时返回 null
   */
  private Boolean isLineAllDone(String lineType, List<FileDevProcess> processes)
  {
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return null;
      }
      java.util.Set<String> seen = new java.util.HashSet<>();
      if (processes != null)
      {
          for (FileDevProcess p : processes)
          {
              String st = p.getStatus();
              if (!"2".equals(st) && !"9".equals(st))
              {
                  // 还有工序没完结
                  return Boolean.FALSE;
              }
              seen.add(p.getProcessCode());
          }
      }
      for (DevLineEnum.ProcessDef def : line.getProcesses())
      {
          if (!seen.contains(def.getCode()))
          {
              return Boolean.FALSE;
          }
      }
      return Boolean.TRUE;
  }


      /**
     * 工序级换人：只换这一道工序的开发人员，同任务下其它工序不受影响。
     * <p>
     * 仅允许状态为「未开始」('0') 的工序换人。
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
        int rows;
        if (process.getTaskId() != null)
        {
            /*
             * 一次派发为每张表各建一道同编码工序（系统线按项目派发），整批一起换。
             * 不带旧人条件：追加表时同编码工序可能分属多人，只换匹配旧人的那部分
             * 会让其余工序换不到且在本列表不可达。
             */
            rows = fileDevProcessMapper.reassignProcessesByScope(process.getTaskId(),
                    process.getLineType(), process.getProcessCode(),
                    dev.getUserId(), dev.getUserName());
        }
        else
        {
            rows = fileDevProcessMapper.reassignProcessDevUser(processId, dev.getUserId(), dev.getUserName());
        }
        if (rows == 0)
        {
            // where 带 status='0'，走到这里说明并发下状态已被改过
            return AjaxResult.error("换人失败：工序状态已变化，请刷新后重试");
        }
        log.info("[DevTask] 工序换人：processId={} {} → {}（{}），影响 {} 道工序",
                processId, process.getDevUserName(), dev.getUserName(), remark, rows);
        // 系统线工序没有中文名，退回按道数描述
        String what = StringUtils.isNotEmpty(process.getProcessName())
                ? "「" + process.getProcessName() + "」"
                : "该任务的 " + rows + " 道工序";
        return AjaxResult.success("已把" + what + "改派给 " + dev.getNickName());
    }

    /** 由支线找组 */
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
   * 取覆盖该文件的任务下的工序记录，供派发页补充文件视角。
   * <p>
   * fileId 或 lineType 为空、文件不属于任何任务、任务下无工序记录时返回 {@code null}。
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
      // 多条命中时取第一条（与 selectSysDevTaskList 的默认排序一致）
      java.util.List<FileDevProcess> rows =
              fileDevProcessMapper.selectByTaskId(tasks.get(0).getTaskId());
      if (rows == null || rows.isEmpty())
      {
          return null;
      }
      return rows;
  }

  /**
   * 工序显示名（提示文案用）：工序名为空时回退到支线名。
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
   * 任务上要落的名称。
   * <p>
   * 系统线：项目名优先，其次 {@code sys_file.project_name}，最后文件名；
   * 非系统线一律用文件名。{@code fileId} 为空时返回 null。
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
          // 取名称失败不抛异常，回落为 null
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

    @Override
    public java.io.File generateTaskDoc(Long taskId, String kind, String dir)
    {
        if (taskId == null || StringUtils.isEmpty(dir))
        {
            return null;
        }
        SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            log.warn("[DevTask] 任务不存在，无法生成任务书：{}", taskId);
            return null;
        }
        if (DevLineEnum.SYSTEM != DevLineEnum.of(task.getLineType()))
        {
            log.warn("[DevTask] 非系统线任务没有任务书：taskId={} line={}", taskId, task.getLineType());
            return null;
        }

        /*
         * 新单 / 升级：本项目没有更早的任务 → 这是第一个任务，算新单。
         * 不依赖派发时的项目是否存在，下载时即可判定。
         */
        boolean isUpgrade = task.getProjectId() != null
                && sysDevTaskMapper.countEarlierTasksInProject(task.getProjectId(), taskId) > 0;

        java.util.List<com.ruoyi.file.domain.FileRequirementItem> reqItems =
                task.getProjectId() == null ? new java.util.ArrayList<>()
                        : fileRequirementItemMapper.selectByProjectId(task.getProjectId());

        java.util.Map<String, String> paths = softwareTaskDocService.generateForTask(
                task.getTaskNo(), isUpgrade, task.getProjectName(),
                task.getExpectFinishTime(), reqItems, dir);

        String key = "instruction".equals(kind) ? "instruction" : "requirements";
        String path = paths.get(key);
        return StringUtils.isEmpty(path) ? null : new java.io.File(path);
    }
}
