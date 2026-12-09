package com.ruoyi.file.devtask;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 派发时落到任务上的名称。 */
@Slf4j
@Component
public class DevTaskNaming
{
    @Autowired
    private FileManageMapper fileManageMapper;

    /**
     * 系统线：项目名优先，其次文件上的项目名，最后文件名。
     * 非系统线用文件名。fileId 为空时返回 null。
     */
    public String resolve(DevLineEnum line, String fileId, String effectiveProjectName)
    {
        if (StringUtils.isNotEmpty(effectiveProjectName))
        {
            return effectiveProjectName;
        }
        if (StringUtils.isEmpty(fileId))
        {
            return null;
        }
        try
        {
            FileManage fm = fileManageMapper.selectFileManageById(fileId);
            if (fm == null)
            {
                return null;
            }
            if (DevLineEnum.SYSTEM == line)
            {
                String pn = fm.getProjectName();
                return StringUtils.isNotEmpty(pn) ? pn : fm.getFileName();
            }
            return fm.getFileName();
        }
        catch (Exception e)
        {
            log.warn("[DevTask] 解析任务名称失败，回落为 null：fileId={} 支线={}", fileId, line, e);
            return null;
        }
    }

    /**
     * 工业化组合：成员文件名用 & 拼起来。其余走 {@link #resolve}。
     */
    public String build(DevLineEnum line, DevGroupEnum group, String comboId, String fileId,
                        String effectiveProjectName, List<String> targetFileIds)
    {
        if (group == DevGroupEnum.INDUSTRIAL && StringUtils.isNotEmpty(comboId)
                && targetFileIds != null && !targetFileIds.isEmpty())
        {
            StringBuilder sb = new StringBuilder();
            for (String fid : targetFileIds)
            {
                String name = null;
                FileManage fm = fileManageMapper.selectFileManageById(fid);
                if (fm != null && StringUtils.isNotEmpty(fm.getFileName()))
                {
                    name = fm.getFileName();
                }
                if (StringUtils.isEmpty(name))
                {
                    name = fid;
                }
                if (sb.length() > 0)
                {
                    sb.append("&");
                }
                sb.append(name);
            }
            if (sb.length() > 0)
            {
                return sb.toString();
            }
        }
        return resolve(line, fileId, effectiveProjectName);
    }
}
