package com.ruoyi.file.service.impl;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 开发任务文档处理器：软件开发任务文档生成与需求条目解析。 */
@Slf4j
@Component
public class DevTaskDocHandler
{

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /** 软件开发任务文档生成 */
    @Autowired
    private com.ruoyi.file.service.ISoftwareTaskDocService softwareTaskDocService;

    /** 需求条目：派发任务时按项目聚合，用于生成任务书 */
    @Autowired
    private com.ruoyi.file.mapper.FileRequirementItemMapper fileRequirementItemMapper;

    /** 任务级需求条目：无需求表建任务时由派发人员填写 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskRequirementMapper taskRequirementMapper;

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
