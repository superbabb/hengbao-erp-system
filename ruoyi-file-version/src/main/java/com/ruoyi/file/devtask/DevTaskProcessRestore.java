package com.ruoyi.file.devtask;

import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.mapper.FileDevProcessMapper;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 结束本线时标成「不适用」的工序，再次派发时恢复成未开始。
 */
@Component
public class DevTaskProcessRestore
{
    @Autowired
    private FileDevProcessMapper fileDevProcessMapper;

    /** @return 实际恢复的工序数 */
    public int apply(List<FileDevProcess> restoreList)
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
}
