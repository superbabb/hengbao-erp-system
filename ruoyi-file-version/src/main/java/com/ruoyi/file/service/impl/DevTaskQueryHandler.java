package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysDevTaskChangeLog;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.system.mapper.SysUserMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_DOING;
import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_CLOSED;
import static com.ruoyi.file.service.impl.DevTaskSupport.PROCESS_NOT_STARTED;

/** 开发任务查询处理器：任务列表、工序定义、需求预填、我的任务与任务详情。 */
@Slf4j
@Component
public class DevTaskQueryHandler
{

    /** 待派发 */
    private static final String TASK_PENDING = "10";

    /** 待结单（开发人员已提交，等验收 / 关闭） */
    private static final String TASK_TO_CLOSE = "30";

    /* 需求列表预填的来源：任务级 / 表级 / 项目级兜底 / 无 */
    private static final String PREFILL_TASK = "task";
    private static final String PREFILL_FILE = "file";
    private static final String PREFILL_PROJECT = "project";
    private static final String PREFILL_NONE = "none";

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileDevProcessMapper fileDevProcessMapper;

    /** 工业化单与任务关联：工序展示按单的数据类型定末端 */
    @Autowired
    private com.ruoyi.file.devtask.IndOrderLookup indOrderLookup;

    @Autowired
    private com.ruoyi.file.mapper.SysIndParamMapper sysIndParamMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileManageMapper fileManageMapper;

    /** 需求条目：派发任务时按项目聚合，用于生成任务书 */
    @Autowired
    private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

    /** 任务级需求条目：无需求表建任务时由派发人员填写 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskRequirementMapper taskRequirementMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    /** 编辑任务的变更日志 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskChangeLogMapper sysDevTaskChangeLogMapper;

    @Autowired
    private DevTaskSupport support;

    /* ================================================================
    查询
    ================================================================ */

    /* ================================================================
    查询
    ================================================================ */

    public List<SysDevTask> selectSysDevTaskList(SysDevTask query)
    {
        return sysDevTaskMapper.selectSysDevTaskList(query);
    }

    public SysDevTask selectSysDevTaskById(Long taskId)
    {
        if (taskId == null)
        {
            return null;
        }
        return sysDevTaskMapper.selectSysDevTaskById(taskId);
    }

    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchAttachableFiles(Long taskId, String keyword)
    {
        SysDevTask task = taskId == null ? null : sysDevTaskMapper.selectSysDevTaskById(taskId);
        if (task == null)
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskMapper.searchAttachableFiles(task.getLineType(), taskId, keyword);
    }

    public java.util.List<SysDevTaskChangeLog> listChangeLogs(Long taskId)
    {
        if (taskId == null)
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskChangeLogMapper.selectByTaskId(taskId);
    }

    /* ================================================================
    编号生成
    ================================================================ */

    public String previewNextTaskNo(String category, String lineType)
    {
        return support.buildNextTaskNo(category, lineType);
    }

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
                log.warn("[DevTask] 既非管理员也非派发人员，拒绝访问任务视图：{}", support.curUser());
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
                        requested, scopeGroups, support.curUser());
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

    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId)
    {
        return listProcessDefs(fileId, lineType, taskId, null);
    }

    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
    String comboId)
    {
        return listProcessDefs(fileId, lineType, taskId, comboId, null);
    }

    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
    String comboId, String assignId)
    {
        return listProcessDefs(fileId, lineType, taskId, comboId, assignId, null);
    }

    /**
     * 工序定义清单。
     *
     * @param paramId 工业化单 ID；非空时末端按该单的数据类型定，优先于从任务反查
     */
    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
    String comboId, String assignId, String paramId)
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
            support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(taskId, lineType));
            support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(taskId, lineType));
            indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(taskId), lineType);
        }
        else if (DevLineEnum.INDUSTRIAL_DEV == line && StringUtils.isNotEmpty(paramId))
        {
            /* 同一版本多张单各看各的工序，不把别的单已派的工序算到本单上 */
            java.util.List<SysDevTask> open = sysDevTaskMapper.selectOpenTasksByParam(paramId, lineType);
            Long currentTaskId = (open == null || open.isEmpty()) ? null : open.get(0).getTaskId();
            if (currentTaskId != null)
            {
                support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
                support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
                indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
            }
            else
            {
                previousRoundClosed = fileDevProcessMapper.countProcessByParam(paramId) > 0;
            }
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
                support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
                support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
                indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
            }
            else if (sysDevTaskMapper.countTaskByCombo(comboId) > 0)
            {
                previousRoundClosed = true;
            }
        }
        else if (StringUtils.isNotEmpty(assignId))
        {
            /*
             * 工业化组新旧版本并行：只认本派发记录的任务。
             * 不能退回按 fileId 查 —— 那会拿到另一版本的任务，
             * 新版本就显示成「已派、等它完结」，永远派不出去。
             * 本记录还没建任务时保持空集，即整条线从头可派。
             */
            java.util.List<SysDevTask> open =
                    sysDevTaskMapper.selectOpenTaskBySourceAssign(fileId, assignId);
            Long currentTaskId = (open == null || open.isEmpty()) ? null : open.get(0).getTaskId();
            if (currentTaskId != null)
            {
                support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
                support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
                indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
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
                support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(currentTaskId, lineType));
                support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(currentTaskId, lineType));
                indexByCode(recordByCode, fileDevProcessMapper.selectByTaskId(currentTaskId), lineType);
            }
            else if (sysDevTaskMapper.selectTaskByFileAndLine(fileId, lineType) != null)
            {
                previousRoundClosed = true;
            }
            else
            {
                support.addAll(dispatched, sysDevTaskMapper.selectAllProcessCodes(fileId, lineType));
                support.addAll(finished, sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType));
                indexByCode(recordByCode, fileDevProcessMapper.selectByFileId(fileId), lineType);
            }
        }

        List<DevLineEnum.ProcessDef> defs = line.processesFor(
                resolveIndDataType(paramId, taskId, fileId, lineType));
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
            // 任务 ID：休眠挂在任务上，前端点休眠时需要
            row.put("taskId", rec == null ? null : rec.getTaskId());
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
     * 工业化单的数据类型。
     * <p>
     * paramId 优先（派发页刚建单时任务可能还没建）；否则从任务反查绑定。
     */
    private String resolveIndDataType(String paramId, Long taskId, String fileId, String lineType)
    {
        if (StringUtils.isNotEmpty(paramId))
        {
            com.ruoyi.file.domain.SysIndParam ind = sysIndParamMapper.selectById(paramId);
            return ind == null ? null : ind.getDataType();
        }
        Long tid = taskId;
        if (tid == null && StringUtils.isNotEmpty(fileId))
        {
            java.util.List<SysDevTask> open =
                    sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
            if (open != null && !open.isEmpty())
            {
                tid = open.get(0).getTaskId();
            }
        }
        if (tid == null)
        {
            return null;
        }
        return indOrderLookup.dataTypeOfTask(tid);
    }

    /* ================================================================
    辅助
    ================================================================ */

    /* ================================================================
    辅助
    ================================================================ */


    public SysDevTask getForDownload(Long taskId)
    {
        return sysDevTaskMapper.selectSysDevTaskById(taskId);
    }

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
        // 工业化单：详情页据此列出旧系统检查表；非工业化任务为空
        com.ruoyi.file.domain.SysIndParam ind = indOrderLookup.orderOfTask(taskId);
        out.put("paramId", ind == null ? null : ind.getParamId());
        if (ind != null)
        {
            out.put("industrialCode", ind.getIndustrialCode());
            out.put("indChipModel", ind.getChipModel());
            out.put("indDataType", ind.getDataType());
        }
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

    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchArchivedByProject(String projectId,
    String excludeFileId)
    {
        if (StringUtils.isEmpty(projectId))
        {
            return new java.util.ArrayList<>();
        }
        return sysDevTaskMapper.searchArchivedByProject(projectId, excludeFileId);
    }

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
        /*
         * 末端二选一：以任务里实际出现的末端为准。
         * 只用默认末端会误判 —— 走 PPT 测试的单，送检永远“没派出”。
         */
        boolean hasPpt = seen.contains(DevLineEnum.END_CODE_PPT);
        boolean hasInspect = seen.contains(DevLineEnum.END_CODE_INSPECT);
        for (DevLineEnum.ProcessDef def : line.getProcesses())
        {
            String code = def.getCode();
            if (DevLineEnum.END_CODE_PPT.equals(code) && hasInspect && !hasPpt)
            {
                continue;
            }
            if (DevLineEnum.END_CODE_INSPECT.equals(code) && hasPpt && !hasInspect)
            {
                continue;
            }
            if (!seen.contains(code))
            {
                return Boolean.FALSE;
            }
        }
        return Boolean.TRUE;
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
}
