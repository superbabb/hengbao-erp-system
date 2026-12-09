package com.ruoyi.file.devtask;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysIndProdTask;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.mapper.SysIndProdTaskMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_CLOSED;

/**
 * 按支线找可复用的未结单任务。没有则返回 null，由派发方新建。
 * 工业化线带了单号时只认这张单自己的任务。
 */
@Slf4j
@Component
public class DevTaskLocate
{
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private SysIndProdTaskMapper sysIndProdTaskMapper;

    /**
     * @param projectId       项目 ID；非空时走系统线
     * @param sourceAssignId  来源组级派发记录；非系统线用它
     * @param lineType        支线编码
     * @param fileId          主需求表 ID；系统线用它找未结单任务
     * @param explicitTaskId  前端指定的任务（无需求表补派）
     * @param comboId         组合 ID
     * @param paramId         工业化单 ID；非空时只找这张单的任务
     */
    public SysDevTask findTaskByLine(String projectId, String sourceAssignId, String lineType,
                                     String fileId, Long explicitTaskId, String comboId, String paramId)
    {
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
        if (StringUtils.isNotEmpty(paramId))
        {
            return findByOrder(paramId, lineType, fileId, comboId);
        }
        if (StringUtils.isEmpty(lineType) || StringUtils.isEmpty(fileId))
        {
            return null;
        }
        SysDevTask hit = findWithoutOrder(projectId, sourceAssignId, lineType, fileId, comboId);
        if (hit != null && DevLineEnum.INDUSTRIAL_DEV.getCode().equals(lineType) && boundToAnyOrder(hit))
        {
            return null;
        }
        return hit;
    }

    /** 这条任务是否已经挂在别的工业化单上。同一张单的任务不挡本次派发。 */
    public boolean heldByOtherOrder(SysDevTask task, String paramId)
    {
        if (task == null || task.getTaskId() == null || StringUtils.isEmpty(paramId))
        {
            return false;
        }
        SysIndProdTask bind = sysIndProdTaskMapper.selectByTaskId(task.getTaskId());
        return bind != null && StringUtils.isNotEmpty(bind.getParamId())
                && !paramId.equals(bind.getParamId());
    }

    /** 这条任务是否已经挂上任意一张工业化单 */
    public boolean boundToAnyOrder(SysDevTask task)
    {
        if (task == null || task.getTaskId() == null)
        {
            return false;
        }
        SysIndProdTask bind = sysIndProdTaskMapper.selectByTaskId(task.getTaskId());
        return bind != null && StringUtils.isNotEmpty(bind.getParamId());
    }

    /** 按工业化单找；本单还没有任务时，仅在这条线上恰好一条未挂单任务才沿用它 */
    private SysDevTask findByOrder(String paramId, String lineType, String fileId, String comboId)
    {
        if (StringUtils.isEmpty(lineType))
        {
            return null;
        }
        List<SysDevTask> bound = sysDevTaskMapper.selectOpenTasksByParam(paramId, lineType);
        if (bound != null && !bound.isEmpty())
        {
            return bound.get(0);
        }
        List<SysDevTask> pool = null;
        if (StringUtils.isNotEmpty(comboId))
        {
            pool = sysDevTaskMapper.selectOpenTaskByCombo(comboId, lineType);
        }
        else if (StringUtils.isNotEmpty(fileId))
        {
            pool = sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
        }
        if (pool == null || pool.isEmpty())
        {
            return null;
        }
        List<SysDevTask> unbound = new ArrayList<>();
        for (SysDevTask t : pool)
        {
            if (heldByOtherOrder(t, paramId))
            {
                return null;
            }
            if (!boundToAnyOrder(t))
            {
                unbound.add(t);
            }
        }
        return unbound.size() == 1 ? unbound.get(0) : null;
    }

    private SysDevTask findWithoutOrder(String projectId, String sourceAssignId, String lineType,
                                        String fileId, String comboId)
    {
        if (StringUtils.isNotEmpty(projectId))
        {
            List<SysDevTask> open = sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
            return (open == null || open.isEmpty()) ? null : open.get(0);
        }
        if (StringUtils.isNotEmpty(comboId))
        {
            List<SysDevTask> ofCombo = sysDevTaskMapper.selectOpenTaskByCombo(comboId, lineType);
            return (ofCombo == null || ofCombo.isEmpty()) ? null : ofCombo.get(0);
        }
        if (StringUtils.isEmpty(sourceAssignId))
        {
            return null;
        }
        List<SysDevTask> list = sysDevTaskMapper.selectOpenTaskBySourceAssign(fileId, sourceAssignId);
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
}
