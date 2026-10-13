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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult insertSysDevTask(SysDevTask task)
    {
        log.info("[DevTask] 新增任务：projectName=[{}] category={} projectType={} 用户={}",
                task.getProjectName(), task.getCategory(), task.getProjectType(), curUser());
        if (StringUtils.isEmpty(task.getProjectName()))
        {
            return AjaxResult.error("请填写项目名称");
        }
        if (StringUtils.isEmpty(task.getCategory()))
        {
            return AjaxResult.error("请选择项目分类（它决定任务编号的前缀）");
        }

        // 编号：用户填了就用用户的（立项书不存在时手工填的场景）
        if (StringUtils.isEmpty(task.getTaskNo()))
        {
            String no = null;
            for (int attempt = 0; attempt < MAX_RETRY; attempt++)
            {
                String candidate = buildNextTaskNo(task.getCategory(), task.getLineType());
                SysDevTask dup = new SysDevTask();
                dup.setTaskNo(candidate);
                List<SysDevTask> exists = sysDevTaskMapper.selectSysDevTaskList(dup);
                if (exists == null || exists.isEmpty())
                {
                    no = candidate;
                    break;
                }
                log.warn("[DevTask] 编号 {} 已存在，重试 {}/{}", candidate, attempt + 1, MAX_RETRY);
            }
            if (no == null)
            {
                return AjaxResult.error("任务编号生成失败，请重试或手工填写编号");
            }
            task.setTaskNo(no);
        }
        else
        {
            // 手工填的也要查重 —— 唯一索引会拦，但报错信息不如这里友好
            SysDevTask dup = new SysDevTask();
            dup.setTaskNo(task.getTaskNo());
            List<SysDevTask> exists = sysDevTaskMapper.selectSysDevTaskList(dup);
            if (exists != null && !exists.isEmpty())
            {
                return AjaxResult.error("任务编号「" + task.getTaskNo() + "」已被占用，请换一个");
            }
        }

        task.setTaskId(IdUtil.getSnowflake().nextId());
        task.setTaskStatus(TASK_PENDING);
        if (task.getOrderTime() == null)
        {
            task.setOrderTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(task.getGroupCode()))
        {
            task.setGroupCode("system_dev");
        }
        task.setCreateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.insertSysDevTask(task);
        // C-c（2026-10-13）：三线统一写「任务↔需求表」关联。
        // 临时建任务可能没有需求表（sourceFileId 为空），那种情况本就不该有关联。
        if (StringUtils.isNotEmpty(task.getSourceFileId()))
        {
            sysDevTaskMapper.insertTaskFile(task.getTaskId(), task.getSourceFileId(), task.getCreateBy());
        }
        log.info("[DevTask] 新增成功：taskId={} taskNo={}", task.getTaskId(), task.getTaskNo());

        AjaxResult result = AjaxResult.success("任务已添加，编号 " + task.getTaskNo());
        result.put("taskId", String.valueOf(task.getTaskId()));
        result.put("taskNo", task.getTaskNo());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateSysDevTask(SysDevTask task)
    {
        if (task.getTaskId() == null)
        {
            return AjaxResult.error("任务ID不能为空");
        }
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(task.getTaskId());
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (TASK_CLOSED.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不能再修改");
        }
        // 编号不允许改（它是业务主键，改了历史引用就对不上了）
        task.setTaskNo(null);
        task.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(task);
        return AjaxResult.success("已保存");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult deleteSysDevTaskById(Long taskId)
    {
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (TASK_CLOSED.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不能删除");
        }
        sysDevTaskMapper.deleteSysDevTaskById(taskId);
        log.info("[DevTask] 已删除（软删）taskId={} taskNo={}", taskId, exist.getTaskNo());
        return AjaxResult.success("已删除");
    }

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
   * 找某条线（派发记录 + 支线）**已有的任务**（2026-09-30）。
   * <p>
   * 一条线只该有一个任务 —— 串行派发会多次调 {@code dispatchTasks}，
   * 每次都新建就会攒出一堆任务（工业化开发派四道就出四个）。
   * <p>
   * 历史遗留可能真有多条，取**任务号最小的**（先建的那个），后续都往它上面挂。
   */
  private SysDevTask findTaskByLine(String sourceAssignId, String lineType)
  {
      if (StringUtils.isEmpty(sourceAssignId) || StringUtils.isEmpty(lineType))
      {
          return null;
      }
      SysDevTask q = new SysDevTask();
      q.setSourceAssignId(sourceAssignId);
      q.setLineType(lineType);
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
       * 上面三个集合只有**编码**，不够 —— 逐工序派发页的「工序明细表」
       * 要显示承接人与完成时间。记录在 sys_file_dev_process 里，按 processCode 索引。
       *
       * fileId 为空（无需求表建任务）时没有记录，留空即可。
       * 同一 code 有多条时后面的覆盖前面的 —— 与 dispatched 集合的口径一致。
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
    public AjaxResult assignTask(Long taskId, Long developUserId, Date expectFinishTime, String remark)
    {
        log.info("[DevTask] 派发：taskId={} developUserId={} 期望完成={} 用户={}",
                taskId, developUserId, expectFinishTime, curUser());
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (developUserId == null)
        {
            return AjaxResult.error("请选择开发人员");
        }
        if (TASK_CLOSED.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不能再派发");
        }
        SysUser dev = sysUserMapper.selectUserById(developUserId);
        if (dev == null)
        {
            return AjaxResult.error("开发人员不存在");
        }
        if (!"0".equals(dev.getStatus()))
        {
            return AjaxResult.error("开发人员「" + dev.getNickName() + "」已停用");
        }

        SysDevTask update = new SysDevTask();
        update.setTaskId(taskId);
        update.setDevelopUserId(dev.getUserId());
        update.setDevelopUserName(dev.getUserName());
        update.setDevelopUserNickName(dev.getNickName());
        update.setTaskStatus(TASK_DOING);
        update.setExpectFinishTime(expectFinishTime);
        update.setRemark(remark);
        update.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(update);
        return AjaxResult.success("已派给「" + dev.getNickName() + "」");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult acceptTask(Long taskId)
    {
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (!TASK_DOING.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("只有「进行中」的任务才能接受");
        }
        Long me = SecurityUtils.getUserId();
        if (exist.getDevelopUserId() != null && !exist.getDevelopUserId().equals(me)
                && !SecurityUtils.isAdmin())
        {
            return AjaxResult.error("这不是派给你的任务");
        }
        SysDevTask update = new SysDevTask();
        update.setTaskId(taskId);
        update.setAcceptTime(DateUtils.getNowDate());
        update.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(update);
        log.info("[DevTask] 已接受任务 taskId={} 用户={}", taskId, SecurityUtils.getUsername());
        return AjaxResult.success("已接受任务");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult finishTask(Long taskId, String attachPath, String attachName, String submitRemark)
    {
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (!TASK_DOING.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("只有「进行中」的任务才能提交完成");
        }
        Long me = SecurityUtils.getUserId();
        // S3.5 第 2 项（2026-09-22）：权限从「任务负责人」改成「任务里有没有我的工序」——
        // 多工序任务的 develop_user_id 是空的，旧判断会直接跳过，变成人人可提交
        if (!SecurityUtils.isAdmin() && !hasMyProcess(taskId, me))
        {
            return AjaxResult.error("这个任务里没有派给你的工序");
        }

        /*
         * S3.5 第 2 项（2026-09-22）：**提交完成不再直接推任务状态**。
         *
         * 以前这里把任务直接置 30 待结单 —— 于是绕过了工序：一级验收（盯工序 status='1'）
         * 看不到东西，二级验收（要求工序全 '2'）永远不满足，任务卡在中间。
         *
         * 现在：提交完成 = 把该任务下**还没开始的工序**都置为「待验收」(1)。
         * 任务状态留在 20，由「工序全部 '2'」来推（见 advanceTaskIfProcessesDone）。
         * 这是「整任务一次性提交」，适合一口气把这条线的活干完；
         * 逐工序分别提交要用工序那个入口（前端第 2 项会做）。
         */
        int submitted = sysDevTaskMapper.submitProcessesByTaskId(taskId, submitRemark);

        SysDevTask update = new SysDevTask();
        update.setTaskId(taskId);
        // 「任务完成时间」以本次提交的时间为准（组长关闭时不再改动它）
        update.setRealFinishTime(DateUtils.getNowDate());
        if (StringUtils.isNotEmpty(attachPath))
        {
            update.setAttachPath(attachPath);
            update.setAttachName(attachName);
        }
        if (StringUtils.isNotEmpty(submitRemark))
        {
            update.setSubmitRemark(submitRemark);
        }
        update.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(update);
        log.info("[DevTask] 已提交完成 taskId={} 影响工序数={} 附件={}", taskId, submitted, attachName);
        return AjaxResult.success("已提交 " + submitted + " 道工序，等待验收");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult verifyTask(Long taskId, boolean pass, String remark)
    {
        SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (exist == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (!TASK_TO_CLOSE.equals(exist.getTaskStatus()))
        {
            return AjaxResult.error("该任务不在「待结单」状态，无需验收");
        }
        SysDevTask update = new SysDevTask();
        update.setTaskId(taskId);
        update.setVerifyBy(SecurityUtils.getUsername());
        update.setVerifyName(nick());
        update.setVerifyTime(DateUtils.getNowDate());
        update.setVerifyRemark(remark);
        if (!pass)
        {
            // 驳回：退回进行中，开发人员可重新提交。已记的 real_finish_time 保留 ——
            // 它记的是上次提交时间，重交时会被覆盖。
            update.setTaskStatus(TASK_DOING);
        }
        update.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(update);
        log.info("[DevTask] 一级验收 taskId={} pass={} 用户={}", taskId, pass, SecurityUtils.getUsername());
        return AjaxResult.success(pass ? "已验收通过，等待组长确认关闭" : "已退回，开发人员可重新提交");
    }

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

        if (affected > 0)
        {
            writeCloseLog(exist, affected, remark, finishAll);
        }

        /*
         * 需求收口 —— 走**唯一**一套口径（{@code IFileAssignService.tryFinish}，
         * 判据是「所有已派的组都完成」）。
         *
         * 2026-09-29 之前这里调的是本类的 tryFinishFile（判据是「任务全部结单」），
         * 与派发侧那套在「强行关闭」等场景下会给出不同答案，已废掉。
         */
        AjaxResult finishResult = fileAssignService.tryFinish(exist.getSourceFileId(),
                "开发任务已结单，自动标记需求已完成");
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
     * 关闭任务时写一条需求级操作记录（2026-09-29）。
     * <p>
     * 两种情形各记各的，谁都不要冒充对方：
     * <ul>
     *   <li>{@code finishAll} —— 「任务已完成，N 道工序一并标记完成」；</li>
     *   <li>强行关闭 —— 「被强行关闭，N 道未完成工序终止」（**不记「验收通过」**，那是没发生过的事）。</li>
     * </ul>
     * 日志失败不影响关闭本身。
     */
    private void writeCloseLog(SysDevTask task, int affected, String remark, boolean finishAll)
    {
        try
        {
            FileManage fileManage = fileManageMapper.selectFileManageById(task.getSourceFileId());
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
            log.error("写任务关闭日志失败：taskId={}", task.getTaskId(), e);
        }
    }


    /* ================================================================
       辅助
       ================================================================ */

  @Override
  public java.util.List<SysUser> listDevelopUsers()
  {
      // 系统组成员 = 可被派活的开发人员。角色标记与第一阶段一致（system）。
      // 表里没数据时返回空集合 —— 前端会提示"暂无可派发的开发人员"。
      return sysDevTaskMapper.selectUsersByRoleKey("system");
  }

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
                                  String projectName, String projectId,
                                  java.util.List<String> fileIds,
                                  java.util.List<java.util.Map<String, Object>> items, String remark)
  {
      log.info("[DevTask] 按工序派人：fileId={} lineType={} projectType={} category={} orderNo={} projectName={} projectId={} fileIds={} 工序数={} 用户={}",
              fileId, lineType, projectType, category, orderNo, projectName, projectId,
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
      if (DevLineEnum.SYSTEM == line && StringUtils.isNotEmpty(fileId)
              && StringUtils.isNotEmpty(projectName))
      {
          SysProject proj = sysProjectService.resolveOrCreate(projectId, projectName);
          if (proj != null)
          {
              effectiveProjectName = proj.getProjectName();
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
      SysDevTask existTask = findTaskByLine(sourceAssignId, lineType);
      Long taskId = existTask != null ? existTask.getTaskId() : IdUtil.getSnowflake().nextId();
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
          done.add(def.getName() + " → " + dev.getNickName());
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
          upd.setUpdateBy(SecurityUtils.getUsername());
          sysDevTaskMapper.updateSysDevTask(upd);
          // C-d：复用已有任务时也要把本次的表补进关联（可能是项目下新增的表；
          // insertTaskFile 幂等，重复的不会插）
          for (String fid : targetFileIds)
          {
              sysDevTaskMapper.insertTaskFile(existTask.getTaskId(), fid, SecurityUtils.getUsername());
          }
          fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
          log.info("[DevTask]   已派（追加到已有任务 {}）新增 {} 道工序：{}",
                  existTask.getTaskNo(), newProcesses.size(), String.join("；", done));
          return AjaxResult.success("已派发：" + String.join("；", done));
      }

      // 这条线还没有任务 → 新建（原逻辑）
      String taskNo = buildNextTaskNo(category, lineType);   // 分类→前缀（箱盒贴 QS，其余 DS）；工业化线 IN
      SysDevTask task = new SysDevTask();
      task.setTaskId(taskId);
      task.setTaskNo(taskNo);
      // C-b（2026-10-13）：系统线带项目名时用它快照；否则沿用旧口径（回退文件名）
      task.setProjectName(StringUtils.isNotEmpty(effectiveProjectName)
              ? effectiveProjectName
              : (StringUtils.isNotEmpty(fileId) ? projectNameOf(fileId) : null));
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
      fileDevProcessMapper.batchInsertFileDevProcess(newProcesses);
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
          if (!g.requiresStaff())
          {
              continue;   // 数据组不需要派人
          }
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

  @Override
  @Transactional(rollbackFor = Exception.class)
  public AjaxResult updateWorkerRemark(Long taskId, String remark)
  {
      SysDevTask exist = sysDevTaskMapper.selectSysDevTaskById(taskId);
      if (exist == null)
      {
          return AjaxResult.error("任务不存在");
      }
      Long me = SecurityUtils.getUserId();
      // 同 finishTask：判据是「这个任务里有没有派给我的工序」（S3.5 第 2 项）
      if (!SecurityUtils.isAdmin() && !hasMyProcess(taskId, me))
      {
          return AjaxResult.error("这个任务里没有派给你的工序");
      }
      SysDevTask update = new SysDevTask();
      update.setTaskId(taskId);
      update.setWorkerRemark(remark);
      update.setUpdateBy(SecurityUtils.getUsername());
      sysDevTaskMapper.updateSysDevTask(update);
      return AjaxResult.success("备注已保存");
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

    /**
     * 这个任务里是否**有活派给我**（S3.5 第 2 项 / 2026-09-22）。
     * <p>
     * 一任务多工序之后，任务上的 develop_user_id 只是「单工序时的快捷字段」，
     * 多工序时它是空的 —— 再拿它当权限判据，空值会让整道判断被跳过，
     * 结果是任何有权限的人都能提交、都能改备注。真相在工序表：
     * 该任务下有工序派给我，我才有权动它。
     */
    private boolean hasMyProcess(Long taskId, Long userId)
    {
        if (taskId == null || userId == null)
        {
            return false;
        }
        return sysDevTaskMapper.countMyProcessesByTaskId(taskId, userId) > 0;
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
   * 取任务上要落的项目名称。
   * <p>
   * C-a（2026-10-13）：原先无条件回退文件名，于是 {@code sys_dev_task.project_name}
   * 存的其实是 {@code fileName}，名实不符。现在优先用需求表上真实的项目名称
   * （系统线派发时写入），只有没填时才回退文件名。
   * <p>
   * 完全向后兼容：存量 {@code sys_file.project_name} 全为空 → 行为与改动前一致。
   */
  private String projectNameOf(String fileId)
  {
      try
      {
          FileManage fm = fileManageMapper.selectFileManageById(fileId);
          if (fm == null)
          {
              return null;
          }
          // 有真实项目名称就用它；没有回退文件名（存量数据与未填项目名的情形）
          String pn = fm.getProjectName();
          return StringUtils.isNotEmpty(pn) ? pn : fm.getFileName();
      }
      catch (Exception e)
      {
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
