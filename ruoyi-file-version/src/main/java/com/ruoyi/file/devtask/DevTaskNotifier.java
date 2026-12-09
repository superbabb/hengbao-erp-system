package com.ruoyi.file.devtask;

import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.service.ISysUserNoticeService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 派发后提醒开发人员。通知失败不影响派发结果。 */
@Slf4j
@Component
public class DevTaskNotifier
{
    @Autowired
    private ISysUserNoticeService sysUserNoticeService;

    public void notifyNew(String taskNo, String taskName, List<FileDevProcess> processes)
    {
        if (processes == null || processes.isEmpty())
        {
            return;
        }
        try
        {
            Set<Long> devIds = new LinkedHashSet<>();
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
}
