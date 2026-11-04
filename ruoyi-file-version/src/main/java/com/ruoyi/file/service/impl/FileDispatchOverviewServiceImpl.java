package com.ruoyi.file.service.impl;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.domain.vo.DispatchLineVo;
import com.ruoyi.file.domain.vo.DispatchOverviewVo;
import com.ruoyi.file.mapper.FileDispatchOverviewMapper;
import com.ruoyi.file.service.IFileDispatchOverviewService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 「所有派发」查询服务实现。
 *
 * @author ruoyi
 */
@Service
public class FileDispatchOverviewServiceImpl implements IFileDispatchOverviewService
{
    /** 该组工序与任务都已结束 */
    private static final String STATE_DONE = "done";

    /** 还有工序或任务没结单 */
    private static final String STATE_RUNNING = "running";

    /** 派发方主动终止 */
    private static final String STATE_CLOSED = "closed";

    /** 派了组但一直没派人 */
    private static final String STATE_IDLE = "idle";

    @Autowired
    private FileDispatchOverviewMapper dispatchOverviewMapper;

    @Override
    public List<DispatchOverviewVo> listFiles(String fileName)
    {
        return dispatchOverviewMapper.selectDispatchFileList(fileName);
    }

    @Override
    public List<DispatchLineVo> linesOf(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return new ArrayList<>();
        }
        List<DispatchLineVo> lines =
                dispatchOverviewMapper.selectDispatchLines(Collections.singletonList(fileId));
        if (lines == null)
        {
            return new ArrayList<>();
        }
        for (DispatchLineVo line : lines)
        {
            line.setGroupLabel(DevGroupEnum.labelOf(line.getGroupCode()));
            line.setLineLabel(resolveLineLabel(line));
            line.setDoneState(resolveDoneState(line));
        }
        return lines;
    }

    /**
     * 支线名：优先用该组已建任务的支线；数据组没有任务，退化为组名。
     */
    private String resolveLineLabel(DispatchLineVo line)
    {
        String label = lineLabelsOf(line.getTaskLines());
        if (label.isEmpty() && intOf(line.getStaffCount()) > 0)
        {
            label = DevGroupEnum.labelOf(line.getGroupCode());
        }
        return label;
    }

    /**
     * 完成状态：关闭优先；其次看人员级线的未完成工序；再看任务结单情况；都没有则是还没派人。
     */
    private String resolveDoneState(DispatchLineVo line)
    {
        if ("1".equals(line.getCloseFlag()))
        {
            return STATE_CLOSED;
        }
        if (intOf(line.getStaffCount()) > 0)
        {
            return intOf(line.getStaffOpen()) == 0 ? STATE_DONE : STATE_RUNNING;
        }
        if (intOf(line.getTaskTotal()) > 0)
        {
            return intOf(line.getTaskOpen()) == 0 ? STATE_DONE : STATE_RUNNING;
        }
        return STATE_IDLE;
    }

    /** 逗号分隔的支线编码 → 「工业化线·开发、工业化线·测试」 */
    private String lineLabelsOf(String codes)
    {
        if (StringUtils.isEmpty(codes))
        {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String code : codes.split(","))
        {
            String trimmed = code.trim();
            if (trimmed.isEmpty())
            {
                continue;
            }
            if (sb.length() > 0)
            {
                sb.append("、");
            }
            sb.append(DevLineEnum.labelOf(trimmed));
        }
        return sb.toString();
    }

    private int intOf(Integer value)
    {
        return value == null ? 0 : value;
    }
}
