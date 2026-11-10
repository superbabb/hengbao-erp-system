package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysDevTaskChangeLog;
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

  /** 需求条目：派发任务时按项目聚合，用于生成任务书 */
  @Autowired
  private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

  /** 任务级需求条目：无需求表建任务时由派发人员填写 */
  @Autowired
  private com.ruoyi.file.mapper.SysDevTaskRequirementMapper taskRequirementMapper;

  /** 软件开发任务文档生成 */
  @Autowired
  private com.ruoyi.file.service.ISoftwareTaskDocService softwareTaskDocService;

  /** 项目实体：系统线派发时解析 / 新建项目 */
  @Autowired
  private com.ruoyi.file.service.ISysProjectService sysProjectService;

  /** 站内通知：派发后提醒开发人员 */
  @Autowired
  private com.ruoyi.file.service.ISysUserNoticeService sysUserNoticeService;

  /** 工序历史表：移除需求表时先归档再删 */
  @Autowired
  private com.ruoyi.file.mapper.FileDevProcessHistMapper fileDevProcessHistMapper;

  /** 增减表后重跑结单判定 */
  @Autowired
  private com.ruoyi.file.service.IFileAssignService fileAssignService;

  /** 编辑任务的变更日志 */
  @Autowired
  private com.ruoyi.file.mapper.SysDevTaskChangeLogMapper sysDevTaskChangeLogMapper;

  /** 派发级记录（查组级那条，作为 source_assign_id） */
  private static final String LEVEL_GROUP = "group";

  /** 工序记录初始状态：未开始 */
  private static final String PROCESS_NOT_STARTED = "0";

  /** 工序完结状态：'2' 验收通过；'9' 已作废 */
  private static final String PROCESS_FINISHED = "2";
  private static final String PROCESS_VOID = "9";

  /** 无需求表任务的工序归属占位：{@code NOFILE:<taskId>} */
  private static final String NO_FILE_KEY_PREFIX = "NOFILE:";

  /* 需求列表预填的来源：任务级 / 表级 / 项目级兜底 / 无 */
  private static final String PREFILL_TASK = "task";
  private static final String PREFILL_FILE = "file";
  private static final String PREFILL_PROJECT = "project";
  private static final String PREFILL_NONE = "none";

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
       编辑任务
       ================================================================ */

    /**
     * 派发人员编辑任务：改基本信息、增减需求表、重算编号。
     * <p>
     * 已结单任务一律禁止；含已完成需求表（60）的任务只能改基本信息，
     * 不能增减表 —— 工作已交付，增减会让工作量凭空变化。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateTaskInfo(java.util.Map<String, Object> body)
    {
        Long taskId = toLong(body.get("taskId"));
        if (taskId == null)
        {
            return AjaxResult.error("缺少任务 ID");
        }
        SysDevTask task = sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return AjaxResult.error("任务不存在");
        }
        if (TASK_CLOSED.equals(task.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不能编辑");
        }
        // 权限：管理员，或该任务所属组的派发人员
        DevGroupEnum group = DevGroupEnum.of(task.getGroupCode());
        if (!SecurityUtils.isAdmin()
                && (group == null || !SecurityUtils.hasRole(group.getDispatcherRole())))
        {
            return AjaxResult.error("只有本组派发人员可以编辑任务");
        }

        java.util.List<String> addFileIds = strList(body.get("addFileIds"));
        java.util.List<String> removeFileIds = strList(body.get("removeFileIds"));
        boolean fileChanged = !addFileIds.isEmpty() || !removeFileIds.isEmpty();

        // 工业化线一表一派且工序串行，增减表会破坏语义 —— 不提供该能力
        if (fileChanged && isIndustrialLine(task.getLineType()))
        {
            return AjaxResult.error("工业化线任务不支持增减需求表");
        }

        // Q4：含已完成需求表的任务只改基本信息
        if (fileChanged && hasFinishedFile(taskId))
        {
            return AjaxResult.error("该任务含已完成的需求表，只能修改基本信息，不能增减需求表");
        }
        // 增表只支持单工序线：多工序线补工序会破坏串行语义，留给逐工序页
        if (!addFileIds.isEmpty())
        {
            DevLineEnum line = DevLineEnum.of(task.getLineType());
            if (line != null && line.getProcesses().size() > 1)
            {
                return AjaxResult.error("「" + line.getLabel()
                        + "」是多工序线，不能在编辑里新增需求表；请到逐工序派发页处理");
            }
        }

        SysDevTask upd = new SysDevTask();
        upd.setTaskId(taskId);

        // 编辑前快照：变更日志用
        String beforeJson = buildTaskSnapshot(taskId);

        // ---------- 项目属性约束 ----------
        /*
         * 项目名命中已有项目时，项目类型与分类必须沿用该项目：
         * 一个项目只有一套属性，同项目下的任务不能被改成别的类型 / 分类。
         * 未命中时允许自由填写，保存时按名称新建项目。
         * 项目自身的属性取自它最近一个任务（sys_project 不存这两列）。
         */
        String newProjectName = body.containsKey("projectName") ? str(body.get("projectName")) : null;
        boolean projectNameChanged = StringUtils.isNotEmpty(newProjectName)
                && !newProjectName.trim().equals(task.getProjectName());
        SysProject matchedProject = null;
        String lockedProjectType = null;
        String lockedCategory = null;
        if (DevLineEnum.SYSTEM == DevLineEnum.of(task.getLineType()))
        {
            // 名字没改时也校验：任务已在某个项目下，就不能把它的属性改跑
            String checkName = projectNameChanged ? newProjectName.trim() : task.getProjectName();
            if (StringUtils.isNotEmpty(checkName))
            {
                java.util.List<SysProject> same = sysProjectService.selectByName(checkName.trim());
                if (same != null && !same.isEmpty())
                {
                    matchedProject = same.get(0);
                    java.util.Map<String, Object> attrs =
                            sysProjectService.latestTaskAttrs(matchedProject.getProjectId());
                    if (attrs != null)
                    {
                        lockedProjectType = str(attrs.get("projectType"));
                        lockedCategory = str(attrs.get("category"));
                    }
                }
            }
        }
        String reqProjectType = body.containsKey("projectType") ? str(body.get("projectType")) : null;
        String reqCategory = str(body.get("category"));
        if (matchedProject != null)
        {
            if (StringUtils.isNotEmpty(lockedProjectType) && StringUtils.isNotEmpty(reqProjectType)
                    && !lockedProjectType.equals(reqProjectType))
            {
                return AjaxResult.error("项目「" + matchedProject.getProjectName()
                        + "」的项目类型是「" + projectTypeLabel(lockedProjectType) + "」，不能修改");
            }
            if (StringUtils.isNotEmpty(lockedCategory) && StringUtils.isNotEmpty(reqCategory)
                    && !lockedCategory.equals(reqCategory))
            {
                return AjaxResult.error("项目「" + matchedProject.getProjectName()
                        + "」的分类是「" + categoryLabelOf(lockedCategory) + "」，不能修改");
            }
        }
        // 命中已有项目时以项目属性为准；未命中时用提交值（空则不改）
        String effectiveProjectType = StringUtils.isNotEmpty(lockedProjectType)
                ? lockedProjectType : reqProjectType;
        String effectiveCategory = StringUtils.isNotEmpty(lockedCategory)
                ? lockedCategory : reqCategory;

        // ---------- 编号：仅分类变化时按新前缀重算，保留原日期段 ----------
        String oldTaskNo = task.getTaskNo();
        String finalTaskNo = oldTaskNo;
        boolean categoryChanged = StringUtils.isNotEmpty(effectiveCategory)
                && !effectiveCategory.equals(task.getCategory());
        if (categoryChanged)
        {
            String datePart = extractDatePart(oldTaskNo);
            if (StringUtils.isEmpty(datePart))
            {
                return AjaxResult.error("原编号格式无法识别，无法按分类重算编号");
            }
            String prefix = isIndustrialLine(task.getLineType())
                    ? PREFIX_INDUSTRIAL
                    : (CAT_BOXLABEL.equals(effectiveCategory) ? PREFIX_BOXLABEL : PREFIX_DEFAULT);
            finalTaskNo = nextTaskNoFor(prefix, datePart);
            upd.setTaskNo(finalTaskNo);
        }

        // ---------- 项目名称迁移 ----------
        /*
         * 与新建任务同一套逻辑 —— 命中已有项目就并过去，否则新建；
         * 解析后把本任务关联的需求表一并迁到该项目下。
         */
        if (projectNameChanged)
        {
            if (DevLineEnum.SYSTEM != DevLineEnum.of(task.getLineType()))
            {
                return AjaxResult.error("只有系统线任务可以修改项目名称");
            }
            SysProject proj = matchedProject != null ? matchedProject
                    : sysProjectService.resolveByName(newProjectName.trim());
            if (proj == null)
            {
                return AjaxResult.error("项目名称不能为空");
            }
            java.util.List<String> taskFileIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
            /*
             * 表已归其他项目时拒绝，避免跨项目搬表；
             * 表无项目、已属目标项目、属本任务原项目、或任务本身无项目时放行。
             */
            java.util.List<String> foreign = new java.util.ArrayList<>();
            for (String fid : taskFileIds)
            {
                FileManage exist = fileManageMapper.selectFileManageById(fid);
                if (exist == null)
                {
                    continue;
                }
                String existPid = exist.getProjectId();
                if (StringUtils.isEmpty(existPid))
                {
                    continue;
                }
                boolean sameProject = existPid.equals(proj.getProjectId())
                        || StringUtils.isEmpty(task.getProjectId())
                        || existPid.equals(task.getProjectId());
                if (!sameProject)
                {
                    foreign.add(StringUtils.isNotEmpty(exist.getFileName())
                            ? exist.getFileName() : fid);
                }
            }
            if (!foreign.isEmpty())
            {
                return AjaxResult.error("以下需求表已归属其他项目，不能一并迁入："
                        + String.join("、", foreign));
            }
            upd.setProjectName(proj.getProjectName());
            upd.setProjectId(proj.getProjectId());
            for (String fid : taskFileIds)
            {
                FileManage fileUpd = new FileManage();
                fileUpd.setFileId(fid);
                fileUpd.setProjectId(proj.getProjectId());
                fileUpd.setProjectName(proj.getProjectName());
                fileUpd.setUpdateBy(SecurityUtils.getUsername());
                fileUpd.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(fileUpd);
            }
            log.info("[DevTask] 任务 {} 项目改为 {}（{}），迁移需求表 {} 张",
                    oldTaskNo, proj.getProjectName(),
                    matchedProject != null ? "命中已有项目" : "新建项目", taskFileIds.size());
        }
        if (StringUtils.isNotEmpty(effectiveProjectType))
        {
            upd.setProjectType(effectiveProjectType);
        }
        if (StringUtils.isNotEmpty(effectiveCategory))
        {
            upd.setCategory(effectiveCategory);
        }
        if (body.containsKey("orderNo"))
        {
            upd.setOrderNo(str(body.get("orderNo")));
        }
        if (body.containsKey("remark"))
        {
            upd.setRemark(str(body.get("remark")));
        }
        if (body.containsKey("workerRemark"))
        {
            upd.setWorkerRemark(str(body.get("workerRemark")));
        }
        // 下单时间不提供修改，故不读 orderTime
        if (body.containsKey("expectFinishTime"))
        {
            Date d = parseDate(body.get("expectFinishTime"));
            if (d != null)
            {
                upd.setExpectFinishTime(d);
                // Q3：两字段语义接近，同步写入，避免排序与超时判断打架
                upd.setDispatchExpectTime(d);
            }
        }
        upd.setUpdateBy(SecurityUtils.getUsername());
        sysDevTaskMapper.updateSysDevTask(upd);

        // ---------- 移除需求表 ----------
        if (!removeFileIds.isEmpty())
        {
            int remain = sysDevTaskMapper.countFilesByTaskId(taskId);
            if (remain - removeFileIds.size() < 1)
            {
                return AjaxResult.error("不能移除全部需求表；如需终止整条线，请用「终止」");
            }
            for (String fid : removeFileIds)
            {
                // 归档后再删：与返工口径统一，历史轮次页能看到这批
                String fname = fileNameOf(fid);
                int archived = fileDevProcessHistMapper.archiveByTaskAndFile(taskId, fid,
                        SecurityUtils.getUsername(), "移除需求表：" + fname,
                        fileDevProcessHistMapper.maxRoundByTaskId(taskId), oldTaskNo);
                int deleted = fileDevProcessMapper.deleteByTaskAndFile(taskId, fid);
                sysDevTaskMapper.deleteTaskFile(taskId, fid);
                /*
                 * 被删的是主文件（source_file_id）时重新指一张，
                 * 否则结单/收口的回退文件会指向已不属本任务的表。
                 */
                if (fid.equals(task.getSourceFileId()))
                {
                    java.util.List<String> remainIds = sysDevTaskMapper.selectFileIdsByTaskId(taskId);
                    SysDevTask repoint = new SysDevTask();
                    repoint.setTaskId(taskId);
                    repoint.setSourceFileId(remainIds == null || remainIds.isEmpty()
                            ? "" : remainIds.get(0));
                    sysDevTaskMapper.updateSysDevTask(repoint);
                }
                log.info("[DevTask] 任务 {} 移除需求表 {}（归档 {} 道工序，删除 {} 道）",
                        oldTaskNo, fid, archived, deleted);
            }
        }

        // ---------- 新增需求表 ----------
        for (String fid : addFileIds)
        {
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm == null || "1".equals(fm.getDeleteFlag()))
            {
                return AjaxResult.error("需求表不存在或已作废：" + fid);
            }
            if ("1".equals(fm.getIsFolder()))
            {
                return AjaxResult.error("文件夹不能加入任务");
            }
            java.util.List<SysDevTask> owned =
                    sysDevTaskMapper.selectOpenTaskByFileAndLine(fid, task.getLineType());
            if (owned != null)
            {
                for (SysDevTask t : owned)
                {
                    if (!t.getTaskId().equals(taskId))
                    {
                        return AjaxResult.error("需求表已在任务「" + t.getTaskNo() + "」中，不能重复关联");
                    }
                }
            }
            sysDevTaskMapper.insertTaskFile(taskId, fid, SecurityUtils.getUsername());
            createProcessesForNewFile(task, fid);
        }

        // ---------- 任务级需求列表（可选） ----------
        Object rawReq = body.get("requirements");
        if (rawReq instanceof java.util.List)
        {
            saveTaskRequirements(taskId, DevLineEnum.of(task.getLineType()),
                    strList(rawReq));
        }

        // 增减表后必须重跑结单判定，否则状态与实际不符
        if (fileChanged)
        {
            fileAssignService.recalcTaskClose(taskId);
        }

        // 变更日志：改前/改后各一份快照；两者相同则不记（避免只点保存也留一条空记录）
        String afterJson = buildTaskSnapshot(taskId);
        if (!java.util.Objects.equals(beforeJson, afterJson))
        {
            SysDevTaskChangeLog changeLog = new SysDevTaskChangeLog();
            changeLog.setTaskId(taskId);
            changeLog.setTaskNo(oldTaskNo);
            changeLog.setChangeType("edit");
            changeLog.setBeforeJson(beforeJson);
            changeLog.setAfterJson(afterJson);
            changeLog.setChangedBy(SecurityUtils.getUsername());
            sysDevTaskChangeLogMapper.insert(changeLog);
        }

        log.info("[DevTask] 编辑任务 taskId={} {} → {}", taskId, oldTaskNo, finalTaskNo);
        AjaxResult result = AjaxResult.success("已保存");
        result.put("taskNo", finalTaskNo);
        return result;
    }

    /**
     * 给新加入任务的需求表补工序行。
     * <p>
     * 只用于单工序线（多工序在调用前已拦下）。无已有工序时补第一道，
     * 承接人取任务上的开发人员，保证开发人员列表能看见这张表。
     */
    private void createProcessesForNewFile(SysDevTask task, String fileId)
    {
        DevLineEnum line = DevLineEnum.of(task.getLineType());
        if (line == null || line.getProcesses().isEmpty())
        {
            return;
        }
        // 已有工序的承接人（同编码），新表沿用；没有则取任务上的开发人员
        Long devUserId = task.getDevelopUserId();
        String devUserName = task.getDevelopUserName();
        String lineType = task.getLineType();
        java.util.List<FileDevProcess> existing = fileDevProcessMapper.selectByTaskId(task.getTaskId());
        if (existing != null)
        {
            for (FileDevProcess p : existing)
            {
                if (!lineType.equals(p.getLineType()))
                {
                    continue;
                }
                if (devUserId == null && p.getDevUserId() != null)
                {
                    devUserId = p.getDevUserId();
                    devUserName = p.getDevUserName();
                }
            }
        }
        DevLineEnum.ProcessDef def = line.getProcesses().get(0);
        FileDevProcess process = new FileDevProcess();
        process.setProcessId(String.valueOf(IdUtil.getSnowflake().nextId()));
        process.setFileId(fileId);
        process.setTaskId(task.getTaskId());
        process.setLineType(lineType);
        process.setProcessCode(def.getCode());
        process.setProcessName(def.getName());
        process.setSeqNo(seqOf(line, def.getCode()));
        process.setNeedAttach(def.isNeedAttach() ? "1" : "0");
        process.setStatus(PROCESS_NOT_STARTED);
        process.setDevUserId(devUserId);
        process.setDevUserName(devUserName);
        process.setCreateBy(SecurityUtils.getUsername());
        fileDevProcessMapper.batchInsertFileDevProcess(java.util.Collections.singletonList(process));
    }

    /** 任务里是否有已完成（60）的需求表 */
    private boolean hasFinishedFile(Long taskId)
    {
        java.util.List<java.util.Map<String, Object>> files = sysDevTaskMapper.selectTaskFiles(taskId);
        if (files == null)
        {
            return false;
        }
        for (java.util.Map<String, Object> f : files)
        {
            Object st = f.get("auditStatus");
            if (st != null && "60".equals(String.valueOf(st)))
            {
                return true;
            }
        }
        return false;
    }

    /** 需求表展示名（没有就用 fileId） */
    private String fileNameOf(String fileId)
    {
        FileManage fm = fileManageMapper.selectFileManageById(fileId);
        if (fm == null)
        {
            return fileId;
        }
        return StringUtils.isNotEmpty(fm.getFileName()) ? fm.getFileName() : fileId;
    }

    /** 从编号里取日期段（yyMMdd）；格式不符返回 null */
    private String extractDatePart(String taskNo)
    {
        if (StringUtils.isEmpty(taskNo))
        {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^[A-Za-z]+(\\d{6})-\\d+$").matcher(taskNo.trim());
        return m.matches() ? m.group(1) : null;
    }

    /** 项目类型的中文名（错误提示用） */
    private String projectTypeLabel(String code)
    {
        if (StringUtils.isEmpty(code))
        {
            return "--";
        }
        switch (code)
        {
            case "A": return "A 类";
            case "B": return "B 类";
            case "C": return "C 类";
            case "D": return "D 类";
            default: return code;
        }
    }

    /** 分类的中文名（错误提示用） */
    private String categoryLabelOf(String code)
    {
        if (StringUtils.isEmpty(code))
        {
            return "--";
        }
        switch (code)
        {
            case "COMM": return "通讯";
            case "SOCIAL": return "社保";
            case "FINANCE": return "金融";
            case "BOXLABEL": return "箱盒贴";
            case "OTHER": return "其它";
            default: return code;
        }
    }

    /** 把 body 里的数组值统一成字符串列表 */
    private java.util.List<String> strList(Object raw)
    {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (!(raw instanceof java.util.List))
        {
            return out;
        }
        for (Object o : (java.util.List<?>) raw)
        {
            if (o == null)
            {
                continue;
            }
            String s = String.valueOf(o).trim();
            if (!s.isEmpty() && !out.contains(s))
            {
                out.add(s);
            }
        }
        return out;
    }

    /** 字符串取值（null 安全） */
    private String str(Object o)
    {
        return o == null ? null : String.valueOf(o);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchAttachableFiles(Long taskId, String keyword)
    {
        SysDevTask task = taskId == null ? null : sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskMapper.searchAttachableFiles(task.getLineType(), taskId, keyword);
    }

    @Override
    public java.util.List<SysDevTaskChangeLog> listChangeLogs(Long taskId)
    {
        if (taskId == null)
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskChangeLogMapper.selectByTaskId(taskId);
    }

    /** 当前任务状态 + 关联表 ID 的快照（变更日志用） */
    private String buildTaskSnapshot(Long taskId)
    {
        SysDevTask t = sysDevTaskMapper.selectSysDevTaskById(taskId);
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        if (t != null)
        {
            m.put("taskNo", t.getTaskNo());
            m.put("projectId", t.getProjectId());
            m.put("projectName", t.getProjectName());
            m.put("projectType", t.getProjectType());
            m.put("category", t.getCategory());
            m.put("orderNo", t.getOrderNo());
            m.put("orderTime", t.getOrderTime() == null ? null : fmt.format(t.getOrderTime()));
            m.put("expectFinishTime",
                    t.getExpectFinishTime() == null ? null : fmt.format(t.getExpectFinishTime()));
            m.put("remark", t.getRemark());
            m.put("workerRemark", t.getWorkerRemark());
        }
        m.put("fileIds", sysDevTaskMapper.selectFileIdsByTaskId(taskId));
        return JSONUtil.toJsonStr(m);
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

    /** 这道工序是否被派发人员标记为「不适用」（结束本线时跳过的后续工序） */
    private boolean isNotApplicable(FileDevProcess p)
    {
        return p != null && p.getDevRemark() != null && p.getDevRemark().startsWith("【不适用】");
    }

    /**
     * 执行「不适用 → 可派」的原地恢复。
     * <p>
     * 派发人员先前结束本线时把后续工序标为不适用，现在又要真派其中一道，
     * 必须把它恢复成未开始并改为新人，否则派发看上去成功、工序却仍是 '9'。
     *
     * @return 实际恢复的工序数
     */
    private int applyNotApplicableRestores(java.util.List<FileDevProcess> restoreList)
    {
        if (restoreList == null || restoreList.isEmpty())
        {
            return 0;
        }
        int restored = 0;
        for (FileDevProcess p : restoreList)
        {
            restored += fileDevProcessMapper.restoreNotApplicableProcess(
                    p.getProcessId(), p.getDevUserId(), p.getDevUserName());
        }
        return restored;
    }

    /**
     * 找某条线已有的任务：一条线对应一个任务。
     * <p>
     * 系统线（传了 projectId）不再按项目定位 —— 一项目可有多条并行任务。
     * 改成按「该需求表 + 该支线上是否还有未结单的任务」定位：
     * 有就继续往那条任务里追加工序（同一张表的工序串行仍属同一条任务），
     * 没有（从未派过 / 已全部结单）就新建一条。
     * 工业化线 / 数据组线保持原逻辑：按 {@code sourceAssignId + lineType} 找。
     *
     * @param projectId      项目 ID；非空时走系统线分支
     * @param sourceAssignId 来源组级派发记录 ID；非系统线用它
     * @param lineType       支线编码
     * @param fileId         主需求表 ID；系统线用它找未结单任务
     * @return 可复用的任务；没有则返回 {@code null}（调用方据此新建）
     */
  private SysDevTask findTaskByLine(String projectId, String sourceAssignId, String lineType,
                                    String fileId, Long explicitTaskId)
  {
      /*
       * 前端显式指定了任务（无需求表补派）：直接用它，不做任何推测。
       * 必须是未结单的工业化线任务 —— 已结单说明那条线已经结束，
       * 应走新建；支线不一致时也拒绝，避免把工序挂错线。
       */
      if (explicitTaskId != null)
      {
          SysDevTask hit = sysDevTaskMapper.selectSysDevTaskById(explicitTaskId);
          if (hit == null || TASK_CLOSED.equals(hit.getTaskStatus()))
          {
              return null;
          }
          if (StringUtils.isNotEmpty(lineType) && !lineType.equals(hit.getLineType()))
          {
              log.warn("[DevTask] 指定任务 {} 的支线是 {}，与本次派发的 {} 不一致，忽略指定任务",
                      hit.getTaskNo(), hit.getLineType(), lineType);
              return null;
          }
          return hit;
      }
      if (StringUtils.isEmpty(lineType))
      {
          return null;
      }
      /*
       * 无需求表：没有可用来定位的键（无 fileId、无来源派发记录）。
       * 不按「本组尚未结单的无表任务」复用 —— 那种复用会让页面一进来就显示
       * 「已派、等它完结」，对只有一道工序的系统线而言等于永久封死入口。
       * 无表派发本身就是「新建一个任务」的入口，每次提交就新建一条。
       */
      if (StringUtils.isEmpty(fileId))
      {
          return null;
      }
      /*
       * 系统线：一项目多任务。定位键不再是项目，而是「该表在本支线上的未结单任务」。
       * 同一张表分步派工序（先派开发、完成后再派测试）沿用同一条任务；
       * 上一批已结单后再派，就新开一条 —— 两批工作变成两条任务并行。
       */
      if (StringUtils.isNotEmpty(projectId))
      {
          java.util.List<SysDevTask> open = sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
          return (open == null || open.isEmpty()) ? null : open.get(0);
      }
      // 工业化线 / 数据组线：按来源派发记录定位；为空时视为需新建
      if (StringUtils.isEmpty(sourceAssignId))
      {
          return null;
      }
      SysDevTask q = new SysDevTask();
      q.setLineType(lineType);
      q.setSourceAssignId(sourceAssignId);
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
                                             java.util.List<String> groupCodes,
                                             java.util.Map<String, Object> filters)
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
      // 管理员默认不限组；但前端按组拆表时会显式指定组，此时按指定组过滤
      if (!admin)
      {
          query.getParams().put("groupCodes", scopeGroups);
      }
      else
      {
          java.util.List<String> requested = new java.util.ArrayList<>();
          if (groupCodes != null)
          {
              for (String gc : groupCodes)
              {
                  if (gc != null && !gc.trim().isEmpty())
                  {
                      requested.add(gc.trim());
                  }
              }
          }
          if (!requested.isEmpty())
          {
              query.getParams().put("groupCodes", requested);
          }
      }
      // 附加筛选：列表参数由逗号分隔串拆成 List，空值不写入（SQL 里按缺失处理）
      applyAdminFilters(query.getParams(), filters);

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

  /**
   * 把前端传来的筛选条件整理进 Mapper 的 params。
   * <p>
   * 列表参数接受两种形式：逗号分隔串（GET 参数常见）与 List。
   * 空串 / 空列表一律不写入 —— SQL 侧靠「参数缺失」判断是否加条件。
   *
   * @param params  传给 Mapper 的参数集
   * @param filters 前端筛选条件（可为 null）
   */
  private void applyAdminFilters(Map<String, Object> params, Map<String, Object> filters)
  {
      if (filters == null || filters.isEmpty())
      {
          return;
      }
      String[] multiKeys = { "categories" };
      for (String key : multiKeys)
      {
          java.util.List<String> vals = toStrList(filters.get(key));
          if (!vals.isEmpty())
          {
              params.put(key, vals);
          }
      }

      // 开发人员：单选，空或非法值不写入
      Object rawDev = filters.get("developUserId");
      if (rawDev != null && !String.valueOf(rawDev).trim().isEmpty())
      {
          try
          {
              params.put("developUserId", Long.parseLong(String.valueOf(rawDev).trim()));
          }
          catch (NumberFormatException e)
          {
              log.warn("[DevTask] 开发人员筛选值非法，已忽略：{}", rawDev);
          }
      }

      // 完成时间范围：统一传 yyyy-MM-dd，SQL 侧把结束日推到次日零点
      String begin = strOrNull(filters.get("finishBegin"));
      String end = strOrNull(filters.get("finishEnd"));
      if (begin != null)
      {
          params.put("finishBegin", begin);
      }
      if (end != null)
      {
          params.put("finishEnd", end);
      }

      // 排序方式：只认两个白名单值，其余走默认口径（避免被拼进 SQL）
      String sortBy = strOrNull(filters.get("sortBy"));
      if ("expectAsc".equals(sortBy) || "expectDesc".equals(sortBy))
      {
          params.put("sortBy", sortBy);
      }
  }

  /** 把逗号分隔串或 List 归一成去空的字符串列表 */
  private java.util.List<String> toStrList(Object raw)
  {
      java.util.List<String> out = new java.util.ArrayList<>();
      if (raw == null)
      {
          return out;
      }
      if (raw instanceof java.util.Collection)
      {
          for (Object o : (java.util.Collection<?>) raw)
          {
              String v = strOrNull(o);
              if (v != null && !out.contains(v))
              {
                  out.add(v);
              }
          }
          return out;
      }
      for (String part : String.valueOf(raw).split(","))
      {
          String v = strOrNull(part);
          if (v != null && !out.contains(v))
          {
              out.add(v);
          }
      }
      return out;
  }

  /** trim 后为空则返回 null */
  private String strOrNull(Object v)
  {
      if (v == null)
      {
          return null;
      }
      String s = String.valueOf(v).trim();
      return s.isEmpty() ? null : s;
  }

  @Override
  public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId)
  {
      return listProcessDefs(fileId, lineType, taskId, null);
  }

  @Override
  public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
                                                   String comboId)
  {
      DevLineEnum line = DevLineEnum.of(lineType);
      if (line == null)
      {
          return new java.util.ArrayList<>();
      }
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      java.util.Set<String> finished = new java.util.HashSet<>();
      // 工序明细记录，按 processCode 索引
      Map<String, FileDevProcess> recordByCode = new java.util.HashMap<>();
      // 上一轮已结束（有历史任务但无未结单任务）：本次展示的是新一轮
      boolean previousRoundClosed = false;
      // 开发人昵称缓存：一条支线最多几道工序，同一人可能重复出现
      Map<Long, String> nickCache = new java.util.HashMap<>();

      if (taskId != null)
      {
          /*
           * 无需求表补派：直接按指定任务取本轮工序。
           * 与有表任务的「未结单任务」分支同一口径：
           * dispatched 排除「不适用」，finished 含全部。
           * 指定任务的支线与请求不一致时返回空 —— 否则页面会把另一条支线
           * 当成可派，提交时后端又因支线不符而新建任务。
           */
          SysDevTask scopeTask = sysDevTaskMapper.selectSysDevTaskById(taskId);
          if (scopeTask == null || !lineType.equals(scopeTask.getLineType()))
          {
              return new java.util.ArrayList<>();
          }
          addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(taskId, lineType));
          addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(taskId, lineType));
          indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(taskId), lineType);
      }
      else if (StringUtils.isNotEmpty(comboId))
      {
          /*
           * 组合派发：只认本组合的任务。
           * 不能退回按 fileId 查 —— 同一张表可同属多个组合，
           * 按表查会把别的组合的工序当成已派，本组合就无法派工序了。
           */
          java.util.List<SysDevTask> open = sysDevTaskMapper.selectOpenTaskByCombo(comboId, lineType);
          Long currentTaskId = (open == null || open.isEmpty()) ? null : open.get(0).getTaskId();
          if (currentTaskId != null)
          {
              addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
              addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
              indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
          }
          else if (sysDevTaskMapper.countTaskByCombo(comboId) > 0)
          {
              previousRoundClosed = true;
          }
      }
      else if (StringUtils.isNotEmpty(fileId))
      {
          /*
           * 局次级：只看当前这一轮。
           *   有未结单任务   → 用该任务的工序判已派 / 已完结；
           *   无但有历史任务 → 上一轮已结束，按新一轮展示（集合留空，
           *                    前面每一道都要本轮重做，旧轮不替本轮开路）；
           *   完全没有任务   → 数据组 / 历史数据，退回文件级。
           */
          java.util.List<SysDevTask> open =
                  sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
          Long currentTaskId = (open == null || open.isEmpty()) ? null : open.get(0).getTaskId();
          if (currentTaskId != null)
          {
              /*
               * dispatched 用于「已派 / 可派」判定，必须排除「不适用」工序：
               * 被结束本线跳过的工序其实从没派过人，不应显示为「已派」。
               * finished 仍用全集 —— 「9」算完结，进度条才正确。
               */
              addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
              addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
              indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
          }
          else if (sysDevTaskMapper.selectTaskByFileAndLine(fileId, lineType) != null)
          {
              previousRoundClosed = true;
          }
          else
          {
              addAll(dispatched, sysDevTaskMapper.selectAllProcessCodes(fileId, lineType));
              addAll(finished, sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType));
              indexByCode(recordByCode, fileDevProcessMapper.selectByFileId(fileId), lineType);
          }
      }

      List<DevLineEnum.ProcessDef> defs = line.getProcesses();
      List<Map<String, Object>> rows = new java.util.ArrayList<>();
      for (int i = 0; i < defs.size(); i++)
      {
          DevLineEnum.ProcessDef def = defs.get(i);
          boolean isDispatched = dispatched.contains(def.getCode());
          boolean isFinished = finished.contains(def.getCode());
          // 可派判定：无需求表且未指定任务时每道都可派（新建任务入口）；
          // 其余情况要求本轮未派过且前序工序本轮均已完结
          boolean dispatchable;
          if (StringUtils.isEmpty(fileId) && taskId == null)
          {
              dispatchable = true;
          }
          else
          {
              dispatchable = !isDispatched;
              for (int j = 0; dispatchable && j < i; j++)
              {
                  if (!finished.contains(defs.get(j).getCode())) {
                      dispatchable = false;
                      break;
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
          // 上一轮已结束、本次为新一轮：前端据此提示
          row.put("previousRoundClosed", previousRoundClosed);
          // 明细表字段：无记录时均为 null，前端显示 --
          FileDevProcess rec = recordByCode.get(def.getCode());
          row.put("processId", rec == null ? null : rec.getProcessId());
          row.put("seqNo", rec == null ? null : rec.getSeqNo());
          row.put("status", rec == null ? null : rec.getStatus());
          row.put("devUserName", rec == null ? null : rec.getDevUserName());
          // 昵称供前端显示「昵称（账号）」：工序表无此列，按 dev_user_id 现查
          row.put("devUserNickName", nickNameOfProcess(rec, nickCache));
          row.put("devFinishTime", rec == null || rec.getDevFinishTime() == null
                  ? null
                  : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(rec.getDevFinishTime()));
          row.put("devRemark", rec == null ? null : rec.getDevRemark());
          rows.add(row);
      }
      return rows;
  }

  /** 把一批工序编码并入集合；null 安全 */
  private void addAll(java.util.Set<String> target, java.util.List<String> codes)
  {
      if (codes != null)
      {
          target.addAll(codes);
      }
  }

  /**
   * 工序承接人的昵称。
   * <p>
   * 工序表没有昵称列，按 {@code dev_user_id} 现查；
   * 账号改过或用户已删时查不到，返回 null 由调用方回落到账号。
   *
   * @param rec       工序记录
   * @param nickCache devUserId → 昵称
   * @return 昵称；取不到返回 null
   */
  private String nickNameOfProcess(FileDevProcess rec, Map<Long, String> nickCache)
  {
      Long uid = rec == null ? null : rec.getDevUserId();
      if (uid == null)
      {
          return null;
      }
      if (nickCache.containsKey(uid))
      {
          return nickCache.get(uid);
      }
      String nick = null;
      try
      {
          SysUser u = sysUserMapper.selectUserById(uid);
          nick = u == null ? null : u.getNickName();
      }
      catch (Exception e)
      {
          log.warn("[DevTask] 取工序承接人昵称失败：devUserId={}", uid, e);
      }
      nickCache.put(uid, nick);
      return nick;
  }

  /** 按 processCode 索引工序记录，只收本支线的行 */
  private void indexByCode(Map<String, FileDevProcess> target,
                           java.util.List<FileDevProcess> rows, String lineType)
  {
      if (rows == null)
      {
          return;
      }
      for (FileDevProcess r : rows)
      {
          if (lineType.equals(r.getLineType()) && r.getProcessCode() != null)
          {
              target.put(r.getProcessCode(), r);
          }
      }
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
        return nextTaskNoFor(prefix, new SimpleDateFormat("yyMMdd").format(new Date()));
    }

    /** 造「前缀 + 指定日期段 + 新序号」的编号（编辑任务重算时复用） */
    private String nextTaskNoFor(String prefix, String datePart)
    {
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
                                  java.util.List<java.util.Map<String, Object>> items, String remark,
                                  java.util.List<String> requirements, Long explicitTaskId,
                                  String comboId)
  {
      log.info("[DevTask] 按工序派人：fileId={} explicitTaskId={} lineType={} projectType={} category={} orderNo={} projectName={} fileIds={} 工序数={} 需求条目数={} 用户={}",
              fileId, explicitTaskId, lineType, projectType, category, orderNo, projectName,
              fileIds, items == null ? 0 : items.size(), requirements == null ? 0 : requirements.size(), curUser());
      if (StringUtils.isEmpty(lineType))
      {
          return AjaxResult.error("支线不能为空");
      }
      // fileId 允许为空（无需求表直接建任务），此时 source_file_id 为 NULL
      if (items == null || items.isEmpty())
      {
          return AjaxResult.error("请至少为一道工序选择开发人员");
      }
      /*
       * 先把工序行校验一遍。
       * 项目解析（resolveByName）会新建项目，校验若放在它之后，
       * 校验失败就会留下一个没有任务的孤儿项目。故提到最前。
       */
      for (java.util.Map<String, Object> item : items)
      {
          String code = item.get("processCode") == null ? null : String.valueOf(item.get("processCode"));
          if (StringUtils.isEmpty(code))
          {
              return AjaxResult.error("有一道工序没填工序编码");
          }
          if (toLong(item.get("devUserId")) == null)
          {
              return AjaxResult.error("请为每一道工序选择开发人员");
          }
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
       * 本任务要关联的全部需求表：系统线可一次派发项目下多张表，
       * 工业化开发线可按组合派发多张表，两者共用同一任务编号；
       * 其余线恒为单表。主文件（第一个）用于 source_file_id 与工序记录的 file_id，
       * 全部表写入中间表 sys_dev_task_file。
       */
      java.util.List<String> targetFileIds = new java.util.ArrayList<>();
      boolean multiFileLine = DevLineEnum.SYSTEM == line || DevLineEnum.INDUSTRIAL_DEV == line;
      if (multiFileLine && fileIds != null && !fileIds.isEmpty())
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
      /* 系统线且项目名非空时，按名称解析或新建项目。
       * 不要求 fileId：「无需求表建任务」也要能归到项目下。 */
      if (DevLineEnum.SYSTEM == line && StringUtils.isNotEmpty(projectName))
      {
          SysProject proj = sysProjectService.resolveByName(projectName);
          if (proj != null)
          {
              /*
               * 项目已完成（其下需求表全部 60）不再拦截派发。
               * 一项目多任务后，「已完成」只代表上一批工作做完了；
               * 再派发就是追加新任务，属于正常业务。
               */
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

      /*
       * 定位可以复用的任务：
       * 指定了 taskId（无需求表补派）→ 直接用该任务；
       * 系统线 → 该表在本支线上的未结单任务（同一张表分步派工序沿用同一条）；
       * 工业化线 → 来源派发记录（source_assign_id）对应的任务。
       */
      SysDevTask existTask = findTaskByLine(effectiveProjectId, sourceAssignId, lineType, fileId,
              explicitTaskId);
      Long taskId = existTask != null ? existTask.getTaskId() : IdUtil.getSnowflake().nextId();

      /*
       * 工序的归属表：无需求表时 targetFileIds 为空，
       * 但 sys_file_dev_process.file_id 非空，必须给一个占位值，
       * 否则建工序循环一次都不转，任务建成而工序为 0 道 ——
       * 开发人员那边永远看不见，派发按钮也永远可点。
       */
      java.util.List<String> processFileIds = targetFileIds.isEmpty()
              ? java.util.Collections.singletonList(NO_FILE_KEY_PREFIX + taskId)
              : targetFileIds;

      /*
       * 局次级判重：只看当前这一轮。
       *   有可复用任务 → 用该任务的已派 / 已完结工序；
       *   没有但历史跑过 → 新一轮，两个集合留空（旧轮不挡新轮，也不替新轮开路）；
       *   完全没跑过 → 文件级兜底（数据组 / 过渡期老数据，工序无 task_id）。
       */
      java.util.Set<String> dispatched = new java.util.HashSet<>();
      java.util.Set<String> finished = new java.util.HashSet<>();
      if (existTask != null)
      {
          /*
           * 派发判重不能把「不适用」的工序算作已派：
           * 派发人员结束本线后又要真派某一工序时，必须能重新派。
           * 无表且未指定任务的（新建入口）existTask 为空，本轮集合留空。
           */
          addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(existTask.getTaskId(), lineType));
          addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(existTask.getTaskId(), lineType));
      }
      else if (StringUtils.isNotEmpty(fileId)
              && sysDevTaskMapper.selectTaskByFileAndLine(fileId, lineType) == null)
      {
          addAll(dispatched, sysDevTaskMapper.selectAllProcessCodes(fileId, lineType));
          addAll(finished, sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType));
      }
      log.info("[DevTask]   来源派发记录 sourceAssignId={} 本轮已派工序={} 复用任务={}",
              sourceAssignId, dispatched, existTask == null ? "新建" : existTask.getTaskNo());

      /*
       * 新一轮：任务覆盖的表若已「已完成」，回退到开发中。
       * 需求表被重新临时派发后自然不算完成，状态必须跟着回退，
       * 否则按 audit_status 过滤的列表会看不见这轮工作。
       */
      if (existTask == null && StringUtils.isNotEmpty(fileId))
      {
          for (String fid : targetFileIds)
          {
              boolean finished60 = com.ruoyi.file.domain.enums.ReqStatusEnum.FINISHED.getCode()
                      .equals(fileReqFlowService.getStatus(fid));
              if (finished60)
              {
                  AjaxResult flow = fileReqFlowService.changeStatus(fid,
                          com.ruoyi.file.domain.enums.ReqActionEnum.REWORK,
                          "临时派单：重新开启一轮");
                  if (flow == null || !"200".equals(String.valueOf(flow.get(AjaxResult.CODE_TAG))))
                  {
                      return flow;
                  }
              }
          }
      }

      /*
       * 工序串行校验：本次要派的每道工序，其在 DevLineEnum 里前面的工序必须
       * 已在**本轮**完结（'2' 验收通过 / '9' 已作废；旧轮不算）。返工不走这里。
       * <p>
       * 无需求表补派（existTask 非空）也要校：指定了任务就说明是往已有线里追加，
       * 不能跳道。真正不校验的只有「无表且无任务」的新建入口。
       */
      java.util.List<DevLineEnum.ProcessDef> defs = line.getProcesses();
      if (StringUtils.isNotEmpty(fileId) || existTask != null)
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

      java.util.List<String> done = new java.util.ArrayList<>();

      /*
       * 指定组派发时防重看组合，不表：有组合的表可同时属于多个组合，
       * 每个组合各有一条任务，按表判重会把第二个组合打回。
       */
      if (StringUtils.isNotEmpty(comboId))
      {
          java.util.List<SysDevTask> ownedCombo = sysDevTaskMapper.selectOpenTaskByCombo(comboId, lineType);
          if (ownedCombo != null)
          {
              for (SysDevTask t : ownedCombo)
              {
                  if (existTask == null || !t.getTaskId().equals(existTask.getTaskId()))
                  {
                      return AjaxResult.error("该组合已在任务「" + t.getTaskNo()
                              + "」中派过本支线，请先完成该任务");
                  }
              }
          }
      }
      else
      {
          /*
           * 无组合的单表派发：每张目标表都只能归一条未结单任务。
           * 多表派发时，若某张表已经在另一条未结单任务里跑着本支线，
           * 再挂到本次任务会让同一张表在同一支线上两处并行（且工序判重会被绕过），直接拒绝。
           */
          for (String fid : targetFileIds)
          {
              java.util.List<SysDevTask> owned = sysDevTaskMapper.selectOpenTaskByFileAndLine(fid, lineType);
              if (owned == null)
              {
                  continue;
              }
              for (SysDevTask t : owned)
              {
                  if (existTask == null || !t.getTaskId().equals(existTask.getTaskId()))
                  {
                      FileManage f = fileManageMapper.selectFileManageById(fid);
                      String fname = (f == null || StringUtils.isEmpty(f.getFileName())) ? fid : f.getFileName();
                      return AjaxResult.error("需求「" + fname + "」已在任务「" + t.getTaskNo()
                              + "」中派过本支线，请先完成该任务，或走临时派单（返工）");
                  }
              }
          }
      }

      /*
       * taskDispatched：任务下本支线「已建过工序」的 (fileId|processCode) 组合。
       * 一次派发会为每张表各建一道同编码工序，故判重必须带 file_id ——
       * 否则同项目追加表时会被误判为「已派过」而漏建工序。
       */
      java.util.Set<String> taskDispatched = new java.util.HashSet<>();
      /*
       * existByKey：(fileId|processCode) → 已有工序记录。
       * 用于「先前被标记不适用、本次要真派」时原地恢复，而不是静默跳过。
       */
      java.util.Map<String, FileDevProcess> existByKey = new java.util.HashMap<>();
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
                      String key = ep.getFileId() + "|" + ep.getProcessCode();
                      taskDispatched.add(key);
                      existByKey.put(key, ep);
                  }
              }
          }
      }
      java.util.List<FileDevProcess> newProcesses = new java.util.ArrayList<>();
      /* 先前标记为不适用、本次要真派而需原地恢复的工序（批量插入后统一执行） */
      java.util.List<FileDevProcess> restoreList = new java.util.ArrayList<>();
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
           *
           * 例外：先前被派发人员「结束本线」标为不适用（'9' + 【不适用】）的工序，
           * 本次既然要真派，就原地恢复为未开始并换人 —— 否则派发看着成功、工序却仍是 '9'。
           */
          for (String fid : processFileIds)
          {
              String key = fid + "|" + processCode;
              if (taskDispatched.contains(key))
              {
                  FileDevProcess old = existByKey.get(key);
                  if (old != null && PROCESS_VOID.equals(old.getStatus()) && isNotApplicable(old))
                  {
                      old.setStatus(PROCESS_NOT_STARTED);
                      old.setDevUserId(dev.getUserId());
                      old.setDevUserName(dev.getUserName());
                      old.setDevFinishTime(null);
                      old.setDevRemark(null);
                      restoreList.add(old);
                  }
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
              /*
               * 上次被强行关闭时作废的工序一并恢复为「未开始」。
               * 只恢复 remark 写明「任务被强行关闭」的那批：
               * 因其它原因置为 9 的（返工、单工序作废）不动。
               * 不恢复的话，重开后的任务只带本次新派的工序，
               * 旧表就停在「需求开发中、工序全作废」的死局里。
               */
              int restored = fileDevProcessMapper.restoreVoidByTaskId(taskId);
              log.warn("[DevTask] 任务 {} 已结单，因追加新工序重新打开；恢复作废工序 {} 道",
                      existTask.getTaskNo(), restored);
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
          // 先前标为不适用、本次真要派的工序：原地恢复
          int restored0 = applyNotApplicableRestores(restoreList);
          if (restored0 > 0)
          {
              log.info("[DevTask]   恢复先前标记为不适用的工序 {} 道", restored0);
          }
          // 任务级需求条目：无需求表建任务、或临时派单补写时由派发人员填写，整表覆盖
          saveTaskRequirements(taskId, line, requirements);
          log.info("[DevTask]   已派（追加到已有任务 {}）新建 {} 道工序：{}",
                  existTask.getTaskNo(), newProcesses.size(), String.join("；", done));
          AjaxResult appended = AjaxResult.success("已派发：" + String.join("；", done));
          appended.put("taskNo", existTask.getTaskNo());
          notifyTaskNewQuietly(existTask.getTaskNo(), existTask.getProjectName(), newProcesses);
          return appended;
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
      task.setComboId(comboId);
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
      // 先前标为不适用、本次真要派的工序：原地恢复
      int restored = applyNotApplicableRestores(restoreList);
      if (restored > 0)
      {
          log.info("[DevTask]   恢复先前标记为不适用的工序 {} 道", restored);
      }
      // 任务级需求条目：无需求表建任务、或临时派单补写时由派发人员填写，整表覆盖
      saveTaskRequirements(task.getTaskId(), line, requirements);
      log.info("[DevTask]   已派：任务 {}（{}）共 {} 道工序：{}",
              taskNo, lineType, newProcesses.size(), String.join("；", done));

      AjaxResult created = AjaxResult.success("已派发：" + String.join("；", done));
      created.put("taskNo", taskNo);
      notifyTaskNewQuietly(taskNo, task.getProjectName(), newProcesses);
      return created;
  }

  /**
   * 派发后提醒开发人员。通知属于附加能力，异常不能影响派发结果。
   *
   * @param taskNo    任务编号
   * @param taskName  任务名称
   * @param processes 本次派出的工序
   */
  private void notifyTaskNewQuietly(String taskNo, String taskName,
                                    java.util.List<FileDevProcess> processes)
  {
      if (processes == null || processes.isEmpty())
      {
          return;
      }
      try
      {
          java.util.Set<Long> devIds = new java.util.LinkedHashSet<>();
          for (FileDevProcess p : processes)
          {
              if (p.getDevUserId() != null)
              {
                  devIds.add(p.getDevUserId());
              }
          }
          if (!devIds.isEmpty())
          {
              sysUserNoticeService.notifyTaskNew(devIds, taskNo, taskName, processes.size());
          }
      }
      catch (Exception e)
      {
          log.warn("[DevTask] 派发通知写入失败 taskNo={}", taskNo, e);
      }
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
        // 任务状态：独立详情页据此显示「进行中 / 已结单」
        out.put("taskStatus", task.getTaskStatus());
        out.put("orderTime", task.getOrderTime());
        out.put("expectFinishTime", task.getExpectFinishTime());
        // 编辑任务用：这几列原本没回传，详情页拿不到就无法预填
        out.put("projectType", task.getProjectType());
        out.put("category", task.getCategory());
        out.put("orderNo", task.getOrderNo());
        out.put("remark", task.getRemark());
        out.put("workerRemark", task.getWorkerRemark());
        out.put("developUserName", task.getDevelopUserName());
        out.put("developUserNickName", task.getDevelopUserNickName());
        /*
         * 项目名只给系统线。
         * 非系统线任务的 project_name 存的是文件名（历史口径的回退值），
         * 直接回传会让工业化线界面出现「项目」字样。
         */
        boolean isSystemLine = DevLineEnum.SYSTEM == DevLineEnum.of(task.getLineType());
        out.put("projectName", isSystemLine ? task.getProjectName() : null);
        // 编辑任务时要用它校验项目迁移
        out.put("projectId", task.getProjectId());
        out.put("files", sysDevTaskMapper.selectTaskFiles(taskId));
        /*
         * 工序一次带全：详情页与弹窗都靠它渲染工序表。
         * 之前由前端另调 listReqProcess(fileId) 再按 taskId 筛，
         * 既多一次全量查询，又会与本次响应竞争写同一个对象。
         * selectByTaskId 已 join sys_user 取昵称，含附件名与开发说明。
         */
        out.put("processes", fileDevProcessMapper.selectByTaskId(taskId));
        log.info("[DevTask] 任务 {} 关联需求表 {} 张，工序 {} 道", task.getTaskNo(),
                sysDevTaskMapper.countFilesByTaskId(taskId),
                out.get("processes") == null ? 0 : ((java.util.List<?>) out.get("processes")).size());
        return out;
    }

public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword,
                                                                                     String groupCode)
    {
        return sysDevTaskMapper.searchDispatchableFiles(keyword, groupCode);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchArchivedByProject(String projectId,
                                                                                        String excludeFileId)
    {
        if (StringUtils.isEmpty(projectId))
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskMapper.searchArchivedByProject(projectId, excludeFileId);
    }

    @Override
    @SuppressWarnings("unchecked")
    public java.util.List<String> listRequirementPrefill(String fileId, String lineType)
    {
        return (java.util.List<String>) prefillRequirementDetail(fileId, lineType).get("items");
    }

    /**
     * 开发需求列表预填，同时告知内容来自哪一级。
     * <p>
     * 优先级：任务级 → 表级 → 项目级。
     * 表级排在项目级之前：审核派发时录入的内容精确到 file_id，
     * 项目级聚合是本项目全部表的合集，直接命中会让不同的表看到同一份内容。
     * 项目级保留为兜底：历史数据里可能只在主表录过需求。
     *
     * @return {@code items}（List&lt;String&gt;）与 {@code source}（task / file / project / none）
     */
    @Override
    public java.util.Map<String, Object> prefillRequirementDetail(String fileId, String lineType)
    {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("items", out);
        result.put("source", PREFILL_NONE);
        if (StringUtils.isEmpty(fileId))
        {
            return result;
        }
        /*
         * ① 任务级：该表在本支线已有未结单任务时，用上次提交的条目。
         * 临时派单重开走这里，优先于审核派发时的表级旧条目。
         */
        if (StringUtils.isNotEmpty(lineType))
        {
            java.util.List<SysDevTask> open =
                    sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
            if (open != null && !open.isEmpty())
            {
                java.util.List<com.ruoyi.file.domain.SysDevTaskRequirement> taskRows =
                        taskRequirementMapper.selectByTaskId(open.get(0).getTaskId());
                if (taskRows != null)
                {
                    for (com.ruoyi.file.domain.SysDevTaskRequirement r : taskRows)
                    {
                        if (r.getContent() != null)
                        {
                            out.add(r.getContent());
                        }
                    }
                }
                if (!out.isEmpty())
                {
                    result.put("source", PREFILL_TASK);
                    return result;
                }
            }
        }
        // ② 表级：审核派发时按这张表录入的，最贴合「这张表该做什么」
        java.util.List<com.ruoyi.file.domain.FileRequirementItem> items =
                fileRequirementItemMapper.selectByFileId(fileId);
        if (items != null)
        {
            for (com.ruoyi.file.domain.FileRequirementItem it : items)
            {
                if (it.getContent() != null)
                {
                    out.add(it.getContent());
                }
            }
        }
        if (!out.isEmpty())
        {
            result.put("source", PREFILL_FILE);
            return result;
        }
        // ③ 项目级兜底：本表没录过，才参考同项目其他表
        String projectId = null;
        com.ruoyi.file.domain.FileManage fm = fileManageMapper.selectFileManageById(fileId);
        if (fm != null && StringUtils.isNotEmpty(fm.getProjectId()))
        {
            projectId = fm.getProjectId();
        }
        if (projectId != null)
        {
            java.util.List<com.ruoyi.file.domain.FileRequirementItem> projRows =
                    fileRequirementItemMapper.selectByProjectId(projectId);
            if (projRows != null)
            {
                for (com.ruoyi.file.domain.FileRequirementItem it : projRows)
                {
                    if (it.getContent() != null)
                    {
                        out.add(it.getContent());
                    }
                }
            }
            if (!out.isEmpty())
            {
                result.put("source", PREFILL_PROJECT);
            }
        }
        return result;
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
   * 保存任务级需求条目。
   * <p>
   * 只在系统线生效。无需求表建任务、以及临时派单重开已有需求表的任务时，
   * 都由派发人员填写或确认，存到任务级（{@code sys_dev_task_requirement}），
   * 与需求表级条目（{@code file_requirement_item}）互不影响。
   * <p>
   * 整表覆盖（与审核派发同口径）：同一任务再次派发并改了列表时，以本次为准。
   * 传 null 表示「本次未提交需求列表」，不动已有条目 —— 便于只追加工序时保留原内容。
   *
   * @param taskId       任务 ID
   * @param line         支线
   * @param requirements 需求描述列表；null 表示不修改
   */
  private void saveTaskRequirements(Long taskId, DevLineEnum line,
                                    java.util.List<String> requirements)
  {
      if (taskId == null || requirements == null || DevLineEnum.SYSTEM != line)
      {
          return;
      }
      java.util.List<com.ruoyi.file.domain.SysDevTaskRequirement> rows = new java.util.ArrayList<>();
      int seq = 0;
      for (String s : requirements)
      {
          if (s == null || s.trim().isEmpty())
          {
              continue;
          }
          seq++;
          com.ruoyi.file.domain.SysDevTaskRequirement it =
                  new com.ruoyi.file.domain.SysDevTaskRequirement();
          it.setRequirementId(com.ruoyi.common.utils.uuid.IdUtils.fastSimpleUUID());
          it.setTaskId(taskId);
          it.setSeqNo(seq);
          it.setContent(s.trim());
          it.setCreateBy(SecurityUtils.getUsername());
          it.setCreateTime(DateUtils.getNowDate());
          rows.add(it);
      }
      // 先删后插：整表覆盖
      taskRequirementMapper.deleteByTaskId(taskId);
      if (!rows.isEmpty())
      {
          taskRequirementMapper.batchInsert(rows);
          log.info("[DevTask]   任务级需求条目已保存：taskId={} {} 条", taskId, rows.size());
      }
      else
      {
          log.info("[DevTask]   任务级需求条目已清空：taskId={}", taskId);
      }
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

        /*
         * 需求条目来源二选一：
         *   任务级（无需求表建任务时派发人员填的）非空 → 只用它；
         *   否则用项目级（审核派发到系统组时按需求表存下的）。
         * 不拼接：项目下可能有多批任务，把别的批次的需求混进本任务书是错的。
         */
        java.util.List<com.ruoyi.file.domain.FileRequirementItem> reqItems =
                resolveRequirementItems(task);

        java.util.Map<String, String> paths = softwareTaskDocService.generateForTask(
                task.getTaskNo(), isUpgrade, task.getProjectName(),
                task.getCreateTime(), task.getExpectFinishTime(), reqItems, dir);

        String key = "instruction".equals(kind) ? "instruction" : "requirements";
        String path = paths.get(key);
        return StringUtils.isEmpty(path) ? null : new java.io.File(path);
    }

    /**
     * 取任务书要用的需求条目。
     * <p>
     * 优先任务级（无需求表建任务时手工填写），为空才回落到项目级（审核派发时按表存下的）。
     * 两者不拼接：项目下可能有多批任务，混入别的批次的需求会弄错任务书内容。
     * <p>
     * 返回类型统一为 {@code FileRequirementItem}，供文档服务直接消费 ——
     * 两类条目在渲染层只用得到 {@code content}，不必为它们各自开一条渲染路径。
     */
    private java.util.List<com.ruoyi.file.domain.FileRequirementItem> resolveRequirementItems(SysDevTask task)
    {
        java.util.List<com.ruoyi.file.domain.FileRequirementItem> out = new java.util.ArrayList<>();

        java.util.List<com.ruoyi.file.domain.SysDevTaskRequirement> taskRows =
                taskRequirementMapper.selectByTaskId(task.getTaskId());
        if (taskRows != null && !taskRows.isEmpty())
        {
            for (com.ruoyi.file.domain.SysDevTaskRequirement r : taskRows)
            {
                com.ruoyi.file.domain.FileRequirementItem it = new com.ruoyi.file.domain.FileRequirementItem();
                it.setRequirementId(r.getRequirementId());
                it.setSeqNo(r.getSeqNo());
                it.setContent(r.getContent());
                out.add(it);
            }
            log.info("[DevTask] 任务书需求条目取自任务级：taskId={} {} 条",
                    task.getTaskId(), out.size());
            return out;
        }

        if (task.getProjectId() != null)
        {
            java.util.List<com.ruoyi.file.domain.FileRequirementItem> projRows =
                    fileRequirementItemMapper.selectByProjectId(task.getProjectId());
            if (projRows != null)
            {
                out.addAll(projRows);
            }
            log.info("[DevTask] 任务书需求条目取自项目级：taskId={} projectId={} {} 条",
                    task.getTaskId(), task.getProjectId(), out.size());
        }
        return out;
    }
}
