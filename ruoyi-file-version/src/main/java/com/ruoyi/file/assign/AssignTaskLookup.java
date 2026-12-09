package com.ruoyi.file.assign;

import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysIndProdTask;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.DevLineEnum;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.mapper.SysIndProdTaskMapper;
import com.ruoyi.file.service.impl.AssignSupport;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 终止、关闭时按需求表、派发记录、组定位未结单任务。 */
@Component
public class AssignTaskLookup
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private SysIndProdTaskMapper sysIndProdTaskMapper;

    /** 组级派发的作用范围：系统组按项目展开成多张表，其余组就是一张。 */
    public List<String> resolveAssignFileIds(FileAssign assign)
    {
        FileManage head = fileManageMapper.selectFileManageById(assign.getFileId());
        List<String> fileIds = new ArrayList<>();
        if (head != null && DevGroupEnum.SYSTEM.getCode().equals(assign.getGroupCode())
                && StringUtils.isNotEmpty(head.getProjectId()))
        {
            fileIds = fileAssignMapper.selectFileIdsByProjectId(head.getProjectId());
        }
        if (fileIds == null || fileIds.isEmpty())
        {
            fileIds = new ArrayList<>();
            fileIds.add(assign.getFileId());
        }
        return fileIds;
    }

    /** 本组下没挂派发记录的未结单任务（旧数据）。 */
    public List<SysDevTask> findUnattributedOpenTasks(String fileId, String groupCode, String lineType)
    {
        List<SysDevTask> result = new ArrayList<>();
        for (SysDevTask t : findOpenTasksOfGroup(fileId, groupCode, lineType))
        {
            if (StringUtils.isEmpty(t.getSourceAssignId()))
            {
                result.add(t);
            }
        }
        return result;
    }

    /** 某派发记录下的未结单任务，不限支线。 */
    public List<SysDevTask> findOpenTasksOfAssign(String fileId, String assignId)
    {
        List<SysDevTask> hits = new ArrayList<>();
        if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(assignId))
        {
            return hits;
        }
        List<SysDevTask> rows = sysDevTaskMapper.selectOpenTaskBySourceAssign(fileId, assignId);
        if (rows != null)
        {
            for (SysDevTask t : rows)
            {
                if (!AssignSupport.TASK_CLOSED.equals(t.getTaskStatus()))
                {
                    hits.add(t);
                }
            }
        }
        return hits;
    }

    /**
     * 这份需求在这个组下的未结单任务。
     * 传了 lineType 时，支线必须属于本组，否则返回空列表。
     */
    public List<SysDevTask> findOpenTasksOfGroup(String fileId, String groupCode, String lineType)
    {
        List<SysDevTask> hits = new ArrayList<>();
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        List<DevLineEnum> lines = new ArrayList<>();
        if (group != null)
        {
            lines.addAll(DevLineEnum.linesOfRole(group.getMemberRole()));
        }
        if (StringUtils.isNotEmpty(lineType))
        {
            boolean owned = false;
            for (DevLineEnum l : lines)
            {
                if (l.getCode().equals(lineType))
                {
                    owned = true;
                    break;
                }
            }
            if (!owned)
            {
                return hits;
            }
            hits.addAll(openTasksOf(fileId, lineType));
            return hits;
        }
        for (DevLineEnum l : lines)
        {
            hits.addAll(openTasksOf(fileId, l.getCode()));
        }
        return hits;
    }

    /** 该任务实际的工序清单。工业化线末端按绑定单的数据类型取。 */
    public List<DevLineEnum.ProcessDef> lineDefsOf(SysDevTask task, DevLineEnum line)
    {
        if (task == null || line == null)
        {
            return line == null ? new ArrayList<>() : line.getProcesses();
        }
        SysIndProdTask bind = sysIndProdTaskMapper.selectByTaskId(task.getTaskId());
        return line.processesFor(bind == null ? null : bind.getDataType());
    }

    private List<SysDevTask> openTasksOf(String fileId, String lineType)
    {
        List<SysDevTask> rows = sysDevTaskMapper.selectOpenTaskByFileAndLine(fileId, lineType);
        List<SysDevTask> result = new ArrayList<>();
        if (rows != null)
        {
            for (SysDevTask t : rows)
            {
                if (!AssignSupport.TASK_CLOSED.equals(t.getTaskStatus()))
                {
                    result.add(t);
                }
            }
        }
        return result;
    }
}
