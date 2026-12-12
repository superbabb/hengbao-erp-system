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
import com.ruoyi.system.mapper.SysUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import static com.ruoyi.common.core.text.Convert.toLong;
import static com.ruoyi.common.utils.DateUtils.parseDate;
import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_DOING;
import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_CLOSED;
import static com.ruoyi.file.service.impl.DevTaskSupport.PROCESS_NOT_STARTED;

/** 开发任务派发处理器：建任务、建工序、组合防重与派发通知。 */
@Slf4j
@Component
public class DevTaskDispatchHandler
{

    /** 派发级记录（查组级那条，作为 source_assign_id） */
    private static final String LEVEL_GROUP = "group";

    /** 工序完结状态：'2' 验收通过；'9' 已作废 */
    private static final String PROCESS_FINISHED = "2";
    private static final String PROCESS_VOID = "9";

    /** 无需求表任务的工序归属占位：{@code NOFILE:<taskId>} */
    private static final String NO_FILE_KEY_PREFIX = "NOFILE:";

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

    /** 工业化单：派发时按单号取数据类型 */
    @Autowired
    private com.ruoyi.file.mapper.SysIndParamMapper sysIndParamMapper;

    /** 项目实体：系统线派发时解析 / 新建项目 */
    @Autowired
    private com.ruoyi.file.service.ISysProjectService sysProjectService;

    /** 组合：工业化线派发时判断表是否已入组合 */
    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    @Autowired
    private DevTaskSupport support;

    @Autowired
    private com.ruoyi.file.devtask.DevTaskLocate taskLocate;

    @Autowired
    private com.ruoyi.file.devtask.DevTaskNaming taskNaming;

    @Autowired
    private com.ruoyi.file.devtask.IndOrderLookup indOrderLookup;

    @Autowired
    private com.ruoyi.file.devtask.DevTaskNotifier taskNotifier;

    @Autowired
    private com.ruoyi.file.devtask.DevTaskProcessRestore processRestore;

    /** 这道工序是否被派发人员标记为「不适用」（结束本线时跳过的后续工序） */
    private boolean isNotApplicable(FileDevProcess p)
    {
        return p != null && p.getDevRemark() != null && p.getDevRemark().startsWith("【不适用】");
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

    /* ================================================================
    派发层 → 任务
    ================================================================ */

    /* ================================================================
    派发层 → 任务
    ================================================================ */

    @Transactional(rollbackFor = Exception.class)
    // 并发派发可能算出同一编号，故以 synchronized 串行化
    public synchronized AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
    String projectType, String category, String orderNo,
    String projectName,
    java.util.List<String> fileIds,
    java.util.List<java.util.Map<String, Object>> items, String remark,
    java.util.List<String> requirements, Long explicitTaskId,
    String comboId, String paramId)
    {
        log.info("[DevTask] 按工序派人：fileId={} explicitTaskId={} lineType={} projectType={} category={} orderNo={} projectName={} fileIds={} 工序数={} 需求条目数={} 工业化单={} 用户={}",
        fileId, explicitTaskId, lineType, projectType, category, orderNo, projectName,
        fileIds, items == null ? 0 : items.size(), requirements == null ? 0 : requirements.size(),
        paramId, support.curUser());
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
        DevGroupEnum group = support.groupOfLine(line);
        if (group == null)
        {
            return AjaxResult.error("支线「" + line.getLabel() + "」没有对应的组");
        }

        // 只认子组：数据组是自助式，没有派人这一步
        if (!group.requiresStaff())
        {
            return AjaxResult.error("「" + group.getLabel() + "」是自助式线，不需要派人");
        }

        /* 工业化单：任务与单绑定，末端工序由单的数据类型定 */
        String indDataType = null;
        if (StringUtils.isNotEmpty(paramId))
        {
            com.ruoyi.file.domain.SysIndParam ind = sysIndParamMapper.selectById(paramId);
            if (ind == null || "1".equals(ind.getDelFlag()))
            {
                return AjaxResult.error("工业化单不存在");
            }
            if ("1".equals(ind.getStatus()))
            {
                return AjaxResult.error("工业化单已休眠");
            }
            indDataType = ind.getDataType();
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

        /*
         * 有组合的表不走单表派发：这类表的工业化线由组合承载，
         * 组合派发（comboId 非空）才放行。
         * 审核中心已剔除工业化组，但临时派单 / 逐工序派发绕过那里，
         * 不在这里拦就会同一条线两处并行、工序判重被绕开。
         */
        if (group == DevGroupEnum.INDUSTRIAL && StringUtils.isEmpty(comboId))
        {
            java.util.List<String> inCombo = new java.util.ArrayList<>();
            for (String fid : targetFileIds)
            {
                if (sysReqComboMapper.countCombosByFile(fid) > 0)
                {
                    FileManage f = fileManageMapper.selectFileManageById(fid);
                    inCombo.add(f == null || StringUtils.isEmpty(f.getFileName())
                            ? fid : f.getFileName());
                }
            }
            if (!inCombo.isEmpty())
            {
                return AjaxResult.error("这些需求表已属于组合，工业化线需按组合派发："
                        + String.join("、", inCombo));
            }
        }

        // 项目类型 / 分类：非工业化线必填（category 决定编号前缀 QS / DS）
        if (!support.isIndustrialLine(lineType))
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
        /* resolveByName 可能新建项目，之后若校验失败需回滚，故标记脏事务 */
        boolean txDirty = false;
        /* 系统线且项目名非空时，按名称解析或新建项目。
         * 不要求 fileId：「无需求表建任务」也要能归到项目下。
         * 需求表 project_id 回写推迟到全部校验通过之后，避免半成品落库。 */
        if (DevLineEnum.SYSTEM == line && StringUtils.isNotEmpty(projectName))
        {
            SysProject proj = sysProjectService.resolveByName(projectName);
            txDirty = true;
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
                    return failDirty(txDirty, "这些需求表已归属其他项目，不能一并派入本项目："
                    + String.join("、", foreign));
                }

                effectiveProjectName = proj.getProjectName();
                effectiveProjectId = proj.getProjectId();
            }
        }

        /*
         * 取组级来源派发记录作为幂等判据；fileId 为空时留空。
         * 组合任务不写：组合派发没有 sys_file_assign 行，前端传来的是
         * 待分派列表合成的 'COMBO:<id>'，落库会污染外键语义；
         * 组合任务不写来源派发记录；带了工业化单时按单找任务。
         */
        String sourceAssignId = StringUtils.isNotEmpty(comboId) ? null : assignId;
        if (StringUtils.isEmpty(sourceAssignId) && StringUtils.isNotEmpty(fileId)
                && StringUtils.isEmpty(comboId))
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
         * 工业化线带了单 → 只找这张单的任务；没带单则不复用已挂到单上的任务。
         */
        SysDevTask existTask = taskLocate.findTaskByLine(effectiveProjectId, sourceAssignId, lineType, fileId,
        explicitTaskId, comboId, paramId);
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
            support.addAll(dispatched, sysDevTaskMapper.selectActiveProcessCodesByTask(existTask.getTaskId(), lineType));
            support.addAll(finished, sysDevTaskMapper.selectFinishedCodesByTask(existTask.getTaskId(), lineType));
        }
        else if (StringUtils.isNotEmpty(fileId)
        && sysDevTaskMapper.selectTaskByFileAndLine(fileId, lineType) == null)
        {
            support.addAll(dispatched, sysDevTaskMapper.selectAllProcessCodes(fileId, lineType));
            support.addAll(finished, sysDevTaskMapper.selectFinishedProcessCodes(fileId, lineType));
        }
        log.info("[DevTask]   来源派发记录 sourceAssignId={} 本轮已派工序={} 复用任务={}",
        sourceAssignId, dispatched, existTask == null ? "新建" : existTask.getTaskNo());

        /*
         * 工序串行校验：本次要派的每道工序，其在 DevLineEnum 里前面的工序必须
         * 已在**本轮**完结（'2' 验收通过 / '9' 已作废；旧轮不算）。返工不走这里。
         * <p>
         * 无需求表补派（existTask 非空）也要校：指定了任务就说明是往已有线里追加，
         * 不能跳道。真正不校验的只有「无表且无任务」的新建入口。
         * <p>
         * 末端二选一：编码合法性看 allProcesses，顺序只校固定部分，
         * 两种末端共用同一位置。
         */
        java.util.List<DevLineEnum.ProcessDef> defs = line.getProcesses();
        java.util.List<DevLineEnum.ProcessDef> validDefs = line.allProcesses();
        int fixedCount = line.getEndProcesses().isEmpty() ? defs.size() : defs.size() - 1;
        if (StringUtils.isNotEmpty(fileId) || existTask != null)
        {
            for (java.util.Map<String, Object> item : items)
            {
                String code = item.get("processCode") == null ? null : String.valueOf(item.get("processCode"));
                int idx = indexOfProcess(validDefs, code);
                if (idx < 0)
                {
                    return failDirty(txDirty, "支线「" + line.getLabel() + "」里没有工序：" + code);
                }
                int upper = Math.min(idx, fixedCount);
                for (int i = 0; i < upper; i++)
                {
                    DevLineEnum.ProcessDef prev = validDefs.get(i);
                    if (!finished.contains(prev.getCode()))
                    {
                        return failDirty(txDirty, "「" + prev.getName() + "」还没有完成，不能先派「"
                        + validDefs.get(idx).getName() + "」—— 这道线要按工序顺序一道一道派");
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
                if (indexOfProcess(validDefs, code) < 0)
                {
                    return failDirty(txDirty, "支线「" + line.getLabel() + "」里没有工序：" + code);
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
            AjaxResult comboOccupied = rejectIfLineOccupied(ownedCombo, existTask, paramId, txDirty,
                    "该组合已在任务「%s」中派过本支线，请先完成该任务");
            if (comboOccupied != null)
            {
                return comboOccupied;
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
                FileManage f = fileManageMapper.selectFileManageById(fid);
                String fname = (f == null || StringUtils.isEmpty(f.getFileName())) ? fid : f.getFileName();
                AjaxResult fileOccupied = rejectIfLineOccupied(owned, existTask, paramId, txDirty,
                        "需求「" + fname + "」已在任务「%s」中派过本支线，请先完成该任务，或走临时派单（返工）");
                if (fileOccupied != null)
                {
                    return fileOccupied;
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
                return failDirty(txDirty, "有一道工序没填工序编码");
            }
            if (devUserId == null)
            {
                return failDirty(txDirty, "请为每一道工序选择开发人员");
            }
            if (dispatched.contains(processCode))
            {
                return failDirty(txDirty, "工序「" + processCode + "」已经派过人了，如需更换请用对应操作");
            }
            // 工序定义必须存在 —— 防止前端传来不在清单里的编码
            DevLineEnum.ProcessDef def = findProcess(line, processCode);
            if (def == null)
            {
                return failDirty(txDirty, "支线「" + line.getLabel() + "」里没有工序：" + processCode);
            }
            /* 末端二选一：与单的数据类型对不上就拒绝，否则建出的工序永远凑不满结单口径 */
            if (StringUtils.isNotEmpty(paramId) && DevLineEnum.INDUSTRIAL_DEV == line
                    && isEndProcessCode(processCode))
            {
                String wantEnd = DevLineEnum.DATA_TYPE_FORMAL.equals(indDataType)
                        ? DevLineEnum.END_CODE_PPT : DevLineEnum.END_CODE_INSPECT;
                if (!wantEnd.equals(processCode))
                {
                    DevLineEnum.ProcessDef want = findProcess(line, wantEnd);
                    return failDirty(txDirty, "该单数据类型为「" + (indDataType == null ? "未填" : indDataType)
                            + "」，末端工序应为「" + (want == null ? wantEnd : want.getName()) + "」");
                }
            }
            /*
             * 组包及其后工序必须已建单：提交时按工序上的单号写编号与包名，
             * 先派出去再建单会让开发人员提交时无处可写。检测表开发完成前不受此限。
             */
            if (DevLineEnum.INDUSTRIAL_DEV == line && StringUtils.isEmpty(paramId)
                    && StringUtils.isEmpty(comboId) && isOrderBoundProcessCode(processCode))
            {
                return failDirty(txDirty, "派发「" + def.getName() + "」前需先建立工业化单");
            }
            SysUser dev = sysUserMapper.selectUserById(devUserId);
            if (dev == null)
            {
                return failDirty(txDirty, "开发人员不存在");
            }
            if (!"0".equals(dev.getStatus()))
            {
                return failDirty(txDirty, "开发人员「" + dev.getNickName() + "」已停用");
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
                process.setSeqNo(support.seqOf(line, processCode));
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

        /* 校验全部通过后再写：项目回写 + 已完成表 REWORK */
        if (StringUtils.isNotEmpty(effectiveProjectId) && !targetFileIds.isEmpty())
        {
            for (String fid : targetFileIds)
            {
                FileManage fileUpd = new FileManage();
                fileUpd.setFileId(fid);
                fileUpd.setProjectId(effectiveProjectId);
                fileUpd.setProjectName(effectiveProjectName);
                fileUpd.setUpdateBy(SecurityUtils.getUsername());
                fileUpd.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(fileUpd);
            }
            txDirty = true;
            log.info("[DevTask] 项目关联已写入需求表 {} 张：projectId={} projectName={}",
                    targetFileIds.size(), effectiveProjectId, effectiveProjectName);
        }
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
                    txDirty = true;
                    if (flow == null || !"200".equals(String.valueOf(flow.get(AjaxResult.CODE_TAG))))
                    {
                        return failDirty(txDirty, flow);
                    }
                }
            }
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
            int restored0 = processRestore.apply(restoreList);
            if (restored0 > 0)
            {
                log.info("[DevTask]   恢复先前标记为不适用的工序 {} 道", restored0);
            }
            // 任务级需求条目：无需求表建任务、或临时派单补写时由派发人员填写，整表覆盖
            support.saveTaskRequirements(taskId, line, requirements);
            // 已有任务补派时确保与工业化单绑定
            indOrderLookup.bindToTask(paramId, existTask.getTaskId(), existTask.getTaskNo(),
                    String.join("；", done));
            log.info("[DevTask]   已派（追加到已有任务 {}）新建 {} 道工序：{}",
            existTask.getTaskNo(), newProcesses.size(), String.join("；", done));
            AjaxResult appended = AjaxResult.success("已派发：" + String.join("；", done));
            appended.put("taskNo", existTask.getTaskNo());
            taskNotifier.notifyNew(existTask.getTaskNo(), existTask.getProjectName(), newProcesses);
            return appended;
        }

        // 该线还没有任务 → 新建
        String taskNo = support.buildNextTaskNo(category, lineType);   // 分类→前缀（箱盒贴 QS，其余 DS）；工业化线 IN
        SysDevTask task = new SysDevTask();
        task.setTaskId(taskId);
        task.setTaskNo(taskNo);
        /*
         * 任务名称：系统线用项目名（无则回退文件名），非系统线只用文件名。
         * 工业化线组合派发例外：把全部成员表名用 & 拼进 project_name，
         * 列表直接展示，不必每次查询动态派生。
         * 仅 INDUSTRIAL + comboId 非空才走拼接，系统线永远不拼。
         */
        String taskProjectName = taskNaming.build(line, group, comboId, fileId,
                effectiveProjectName, targetFileIds);
        task.setProjectName(taskProjectName);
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
        int restored = processRestore.apply(restoreList);
        if (restored > 0)
        {
            log.info("[DevTask]   恢复先前标记为不适用的工序 {} 道", restored);
        }
        // 任务级需求条目：无需求表建任务、或临时派单补写时由派发人员填写，整表覆盖
        support.saveTaskRequirements(task.getTaskId(), line, requirements);
        // 与工业化单绑定：单号写到组包及其后工序上
        indOrderLookup.bindToTask(paramId, task.getTaskId(), taskNo, String.join("；", done));
        log.info("[DevTask]   已派：任务 {}（{}）共 {} 道工序：{}",
        taskNo, lineType, newProcesses.size(), String.join("；", done));

        AjaxResult created = AjaxResult.success("已派发：" + String.join("；", done));
        created.put("taskNo", taskNo);
        taskNotifier.notifyNew(taskNo, task.getProjectName(), newProcesses);
        return created;
    }

    /** 事务已有写入时，AjaxResult.error 需先标记回滚，避免半成品提交 */
    /**
     * 别的未结单任务是否挡住本次派发。
     * 带了工业化单时，挂在其他单上的任务不挡。message 里的 %s 换成任务号。
     */
    private AjaxResult rejectIfLineOccupied(java.util.List<SysDevTask> owned, SysDevTask existTask,
                                            String paramId, boolean txDirty, String message)
    {
        if (owned == null)
        {
            return null;
        }
        for (SysDevTask t : owned)
        {
            if (existTask != null && t.getTaskId() != null && t.getTaskId().equals(existTask.getTaskId()))
            {
                continue;
            }
            if (StringUtils.isNotEmpty(paramId) && taskLocate.heldByOtherOrder(t, paramId))
            {
                continue;
            }
            if (StringUtils.isEmpty(paramId) && taskLocate.boundToAnyOrder(t))
            {
                return failDirty(txDirty, "请指定工业化单后再派发");
            }
            String taskNo = t.getTaskNo() == null ? String.valueOf(t.getTaskId()) : t.getTaskNo();
            return failDirty(txDirty, String.format(message, taskNo));
        }
        return null;
    }

    private AjaxResult failDirty(boolean txDirty, String message)
    {
        if (txDirty)
        {
            support.markRollbackOnly();
        }
        return AjaxResult.error(message);
    }

    private AjaxResult failDirty(boolean txDirty, AjaxResult result)
    {
        if (txDirty)
        {
            support.markRollbackOnly();
        }
        return result == null ? AjaxResult.error("操作失败") : result;
    }

    /** 在支线的工序清单里按编码找定义 */
    private DevLineEnum.ProcessDef findProcess(DevLineEnum line, String processCode)
    {
        for (DevLineEnum.ProcessDef def : line.allProcesses())
        {
            if (def.getCode().equals(processCode))
            {
                return def;
            }
        }
        return null;
    }

    /** 是不是末端候选工序（PPT 测试 / 送检出报告） */
    private boolean isEndProcessCode(String processCode)
    {
        return DevLineEnum.END_CODE_PPT.equals(processCode)
                || DevLineEnum.END_CODE_INSPECT.equals(processCode);
    }

    /** 该工序是否归属已建单的范围：组包及其后各道 */
    private boolean isOrderBoundProcessCode(String processCode)
    {
        return AssignSupport.PROCESS_CODE_PACKAGE.equals(processCode)
                || isEndProcessCode(processCode);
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

}
