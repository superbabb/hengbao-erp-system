package com.ruoyi.file.devtask;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import static com.ruoyi.file.service.impl.DevTaskSupport.TASK_CLOSED;

/**
 * 按支线找可复用的未结单任务。没有则返回 null，由派发方新建。
 */
@Slf4j
@Component
public class DevTaskLocate
{
    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    /**
     * @param projectId       项目 ID；非空时走系统线
     * @param sourceAssignId  来源组级派发记录；非系统线用它
     * @param lineType        支线编码
     * @param fileId          主需求表 ID；系统线用它找未结单任务
     * @param explicitTaskId  前端指定的任务（无需求表补派）
     * @param comboId         组合 ID
     */
    public SysDevTask findTaskByLine(String projectId, String sourceAssignId, String lineType,
                                     String fileId, Long explicitTaskId, String comboId)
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
        if (StringUtils.isEmpty(lineType) || StringUtils.isEmpty(fileId))
        {
            return null;
        }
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
