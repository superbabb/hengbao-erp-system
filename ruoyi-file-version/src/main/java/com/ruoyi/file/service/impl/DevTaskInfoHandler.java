package com.ruoyi.file.service.impl;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 任务信息读取：已完成需求表判定、文件名、编号日期段、项目类型与分类标签。 */
@Component
public class DevTaskInfoHandler
{

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileManageMapper fileManageMapper;

    /** 任务里是否有已完成（60）的需求表 */
    public boolean hasFinishedFile(Long taskId)
    {
        java.util.List<java.util.Map<String, Object>> files = sysDevTaskMapper.selectTaskFiles(taskId);
        if (files == null)
        {
            return false;
        }
        for (java.util.Map<String, Object> f : files)
        {
            Object st = f.get("auditStatus");
            if (st != null && "60".equals(String.valueOf(st)))
            {
                return true;
            }
        }
        return false;
    }

    /** 需求表展示名（没有就用 fileId） */
    public String fileNameOf(String fileId)
    {
        FileManage fm = fileManageMapper.selectFileManageById(fileId);
        if (fm == null)
        {
            return fileId;
        }
        return StringUtils.isNotEmpty(fm.getFileName()) ? fm.getFileName() : fileId;
    }

    /** 从编号里取日期段（yyMMdd）；格式不符返回 null */
    public String extractDatePart(String taskNo)
    {
        if (StringUtils.isEmpty(taskNo))
        {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
        .compile("^[A-Za-z]+(\\d{6})-\\d+$").matcher(taskNo.trim());
        return m.matches() ? m.group(1) : null;
    }

    /** 项目类型的中文名（错误提示用） */
    public String projectTypeLabel(String code)
    {
        if (StringUtils.isEmpty(code))
        {
            return "--";
        }
        switch (code)
        {
            case "A": return "A 类";
            case "B": return "B 类";
            case "C": return "C 类";
            case "D": return "D 类";
            default: return code;
        }
    }

    /** 分类的中文名（错误提示用） */
    public String categoryLabelOf(String code)
    {
        if (StringUtils.isEmpty(code))
        {
            return "--";
        }
        switch (code)
        {
            case "COMM": return "通讯";
            case "SOCIAL": return "社保";
            case "FINANCE": return "金融";
            case "BOXLABEL": return "箱盒贴";
            case "OTHER": return "其它";
            default: return code;
        }
    }
}
