package com.ruoyi.file.assign;

import cn.hutool.json.JSONUtil;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysDevTaskChangeLog;
import com.ruoyi.file.mapper.SysDevTaskChangeLogMapper;
import com.ruoyi.file.service.impl.AssignSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 终止本线后写任务变更日志。写失败不影响终止本身。 */
@Slf4j
@Component
public class AssignTerminateLog
{
    @Autowired
    private SysDevTaskChangeLogMapper sysDevTaskChangeLogMapper;

    /** 终止前的快照。结单会改状态，调用方要在改状态之前取。 */
    public String before(SysDevTask task, String remark)
    {
        return snapshot(task, remark, false);
    }

    public void write(SysDevTask task, String beforeJson, String remark)
    {
        if (task == null || task.getTaskId() == null)
        {
            return;
        }
        try
        {
            SysDevTaskChangeLog changeLog = new SysDevTaskChangeLog();
            changeLog.setTaskId(task.getTaskId());
            changeLog.setTaskNo(task.getTaskNo());
            changeLog.setChangeType("terminate");
            changeLog.setBeforeJson(beforeJson);
            changeLog.setAfterJson(snapshot(task, remark, true));
            changeLog.setChangedBy(SecurityUtils.getUsername());
            sysDevTaskChangeLogMapper.insert(changeLog);
            log.info("[AssignSvc] 任务 {} 终止日志已写入", task.getTaskNo());
        }
        catch (Exception e)
        {
            log.warn("[AssignSvc] 任务 {} 终止日志写入失败，不影响终止结果", task.getTaskNo(), e);
        }
    }

    private String snapshot(SysDevTask task, String remark, boolean isAfter)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("taskNo", task == null ? null : task.getTaskNo());
        m.put("taskStatus", isAfter ? AssignSupport.TASK_CLOSED
                : (task == null ? null : task.getTaskStatus()));
        m.put("terminateReason", isAfter
                ? (StringUtils.isEmpty(remark) ? "（未填）" : remark) : null);
        return JSONUtil.toJsonStr(m);
    }
}
