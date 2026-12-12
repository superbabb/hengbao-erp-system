package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysDevTaskChangeLog;
import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import java.text.SimpleDateFormat;
import java.util.Date;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import static com.ruoyi.common.core.text.Convert.toLong;
import static com.ruoyi.common.utils.DateUtils.parseDate;
import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_CLOSED;
import static com.ruoyi.file.service.impl.DevTaskSupport.CAT_BOXLABEL;
import static com.ruoyi.file.service.impl.DevTaskSupport.PREFIX_BOXLABEL;
import static com.ruoyi.file.service.impl.DevTaskSupport.PREFIX_DEFAULT;
import static com.ruoyi.file.service.impl.DevTaskSupport.PREFIX_INDUSTRIAL;
import static com.ruoyi.file.service.impl.DevTaskSupport.PROCESS_NOT_STARTED;

/** 开发任务编辑处理器：基本信息、增减需求表、编号重算、删除重派与工序换人。 */
@Slf4j
@Component
public class DevTaskUpdateHandler
{

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileManageMapper fileManageMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

    /** 工序历史表：移除需求表时先归档再删 */
    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessHistMapper fileDevProcessHistMapper;

    /** 增减表后重跑结单判定 */
    @Autowired
    private com.ruoyi.file.service.IFileAssignService fileAssignService;

    /** 编辑任务的变更日志 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskChangeLogMapper sysDevTaskChangeLogMapper;

    /** 项目实体：系统线派发时解析 / 新建项目 */
    @Autowired
    private com.ruoyi.file.service.ISysProjectService sysProjectService;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private DevTaskSupport support;

    @Autowired
    private DevTaskInfoHandler info;

    /* ================================================================
    新增 / 修改 / 删除
    ================================================================ */

    /* ================================================================
    新增 / 修改 / 删除
    ================================================================ */

    /**
     * 删除工业化线的任务：物理删掉任务下的工序，再软删任务本身，使该支线回到「待派发」。
     * 工序记录会让该支线仍算「已派」，故必须一并删除。
     */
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
        if (!support.isIndustrialLine(exist.getLineType()))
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

    /* ================================================================
    编辑任务
    ================================================================ */

    /**
     * 派发人员编辑任务：改基本信息、增减需求表、重算编号。
     * <p>
     * 已结单任务一律禁止；含已完成需求表（60）的任务只能改基本信息，
     * 不能增减表 —— 工作已交付，增减会让工作量凭空变化。
     */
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
        if (fileChanged && support.isIndustrialLine(task.getLineType()))
        {
            return AjaxResult.error("工业化线任务不支持增减需求表");
        }

        // Q4：含已完成需求表的任务只改基本信息
        if (fileChanged && info.hasFinishedFile(taskId))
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
                + "」的项目类型是「" + info.projectTypeLabel(lockedProjectType) + "」，不能修改");
            }
            if (StringUtils.isNotEmpty(lockedCategory) && StringUtils.isNotEmpty(reqCategory)
            && !lockedCategory.equals(reqCategory))
            {
                return AjaxResult.error("项目「" + matchedProject.getProjectName()
                + "」的分类是「" + info.categoryLabelOf(lockedCategory) + "」，不能修改");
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
            String datePart = info.extractDatePart(oldTaskNo);
            if (StringUtils.isEmpty(datePart))
            {
                return AjaxResult.error("原编号格式无法识别，无法按分类重算编号");
            }
            String prefix = support.isIndustrialLine(task.getLineType())
            ? PREFIX_INDUSTRIAL
            : (CAT_BOXLABEL.equals(effectiveCategory) ? PREFIX_BOXLABEL : PREFIX_DEFAULT);
            finalTaskNo = support.nextTaskNoFor(prefix, datePart);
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
                String fname = info.fileNameOf(fid);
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
            support.saveTaskRequirements(taskId, DevLineEnum.of(task.getLineType()),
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
        process.setSeqNo(support.seqOf(line, def.getCode()));
        process.setNeedAttach(def.isNeedAttach() ? "1" : "0");
        process.setStatus(PROCESS_NOT_STARTED);
        process.setDevUserId(devUserId);
        process.setDevUserName(devUserName);
        process.setCreateBy(SecurityUtils.getUsername());
        fileDevProcessMapper.batchInsertFileDevProcess(java.util.Collections.singletonList(process));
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

    /**
     * 工序级换人：只换这一道工序的开发人员，同任务下其它工序不受影响。
     * <p>
     * 仅允许状态为「未开始」('0') 的工序换人。
     */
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
        DevGroupEnum group = support.groupOfLine(line);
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

    /**
     * 任务休眠：检测表开发完成后不能继续派时先停手，需要时再从待重启页恢复。
     * 前置：该任务的检测表工序已经完成并验收通过。
     *
     * @param taskId 任务 ID
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult sleepTask(Long taskId)
    {
        SysDevTask task = taskId == null ? null : sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null || "1".equals(task.getDelFlag()))
        {
            return AjaxResult.error("任务不存在");
        }
        if (TASK_CLOSED.equals(task.getTaskStatus()))
        {
            return AjaxResult.error("任务已结单，不需要休眠");
        }
        if ("1".equals(task.getSleepFlag()))
        {
            return AjaxResult.error("该任务已休眠");
        }
        if (!checklistDone(taskId))
        {
            return AjaxResult.error("检测表开发完成后才能休眠");
        }
        int rows = sysDevTaskMapper.updateSleepState(taskId, "1", SecurityUtils.getUsername());
        if (rows == 0)
        {
            return AjaxResult.error("休眠失败，请刷新后重试");
        }
        log.info("[DevTask] 任务 {} 已休眠（检测表完成）", task.getTaskNo());
        return AjaxResult.success("已休眠");
    }

    /**
     * 任务重启：回到可继续派发的状态。
     *
     * @param taskId 任务 ID
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult wakeTask(Long taskId)
    {
        SysDevTask task = taskId == null ? null : sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null || "1".equals(task.getDelFlag()))
        {
            return AjaxResult.error("任务不存在");
        }
        if (!"1".equals(task.getSleepFlag()))
        {
            return AjaxResult.error("该任务未休眠");
        }
        int rows = sysDevTaskMapper.updateSleepState(taskId, "0", SecurityUtils.getUsername());
        if (rows == 0)
        {
            return AjaxResult.error("重启失败，请刷新后重试");
        }
        log.info("[DevTask] 任务 {} 已重启", task.getTaskNo());
        return AjaxResult.success("已重启");
    }

    /** 该任务的检测表工序是否已完成并验收通过 */
    private boolean checklistDone(Long taskId)
    {
        if (taskId == null)
        {
            return false;
        }
        java.util.List<FileDevProcess> rows = fileDevProcessMapper.selectByTaskId(taskId);
        if (rows == null || rows.isEmpty())
        {
            return false;
        }
        boolean hasChecklist = false;
        for (FileDevProcess p : rows)
        {
            if (!"ind_checklist".equals(p.getProcessCode()))
            {
                continue;
            }
            hasChecklist = true;
            // 作废（结束本线跳过）也算这一道不需要做
            if (!"2".equals(p.getStatus()) && !"9".equals(p.getStatus()))
            {
                return false;
            }
        }
        return hasChecklist;
    }
}
