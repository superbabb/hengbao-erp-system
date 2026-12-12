package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysDevTask;
import com.ruoyi.file.domain.SysDevTaskChangeLog;
import com.ruoyi.file.service.ISysDevTaskService;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 开发任务服务实现
 */
@Slf4j
@Service
public class SysDevTaskServiceImpl implements ISysDevTaskService
{
    @Autowired
    private DevTaskDispatchHandler devTaskDispatchHandler;

    @Autowired
    private DevTaskUpdateHandler devTaskUpdateHandler;

    @Autowired
    private DevTaskQueryHandler devTaskQueryHandler;

    @Autowired
    private DevTaskDocHandler devTaskDocHandler;

    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    @Override
    public List<SysDevTask> selectSysDevTaskList(SysDevTask query)
    {
        return devTaskQueryHandler.selectSysDevTaskList(query);
    }

    @Override
    public SysDevTask selectSysDevTaskById(Long taskId)
    {
        return devTaskQueryHandler.selectSysDevTaskById(taskId);
    }

    @Override
    public AjaxResult deleteAndRedispatch(String fileId, String lineType)
    {
        return devTaskUpdateHandler.deleteAndRedispatch(fileId, lineType);
    }

    @Override
    public AjaxResult updateTaskInfo(java.util.Map<String, Object> body)
    {
        return devTaskUpdateHandler.updateTaskInfo(body);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchAttachableFiles(Long taskId, String keyword)
    {
        return devTaskQueryHandler.searchAttachableFiles(taskId, keyword);
    }

    @Override
    public java.util.List<SysDevTaskChangeLog> listChangeLogs(Long taskId)
    {
        return devTaskQueryHandler.listChangeLogs(taskId);
    }

    @Override
    public String previewNextTaskNo(String category, String lineType)
    {
        return devTaskQueryHandler.previewNextTaskNo(category, lineType);
    }

    @Override
    public Map<String, Object> listAllForAdmin(Integer pageNum, Integer pageSize, String keyword,
    java.util.List<String> groupCodes,
    java.util.Map<String, Object> filters)
    {
        return devTaskQueryHandler.listAllForAdmin(pageNum, pageSize, keyword, groupCodes, filters);
    }

    @Override
    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId)
    {
        return devTaskQueryHandler.listProcessDefs(fileId, lineType, taskId);
    }

    @Override
    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
    String comboId)
    {
        return devTaskQueryHandler.listProcessDefs(fileId, lineType, taskId, comboId);
    }

    @Override
    public List<Map<String, Object>> listProcessDefs(String fileId, String lineType, Long taskId,
    String comboId, String assignId, String paramId)
    {
        return devTaskQueryHandler.listProcessDefs(fileId, lineType, taskId, comboId, assignId, paramId);
    }

    @Override
    public SysDevTask getForDownload(Long taskId)
    {
        return devTaskQueryHandler.getForDownload(taskId);
    }

    @Override
    public synchronized AjaxResult dispatchTasks(String fileId, String assignId, String lineType,
    String projectType, String category, String orderNo,
    String projectName,
    java.util.List<String> fileIds,
    java.util.List<java.util.Map<String, Object>> items, String remark,
    java.util.List<String> requirements, Long explicitTaskId,
    String comboId, String paramId)
    {
        return devTaskDispatchHandler.dispatchTasks(fileId, assignId, lineType, projectType, category, orderNo, projectName, fileIds, items, remark, requirements, explicitTaskId, comboId, paramId);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> listPendingDispatch(String groupCode)
    {
        return devTaskQueryHandler.listPendingDispatch(groupCode);
    }

    @Override
    public java.util.List<SysDevTask> listMyDevTasks(String tab)
    {
        return devTaskQueryHandler.listMyDevTasks(tab);
    }

    @Override
    public java.util.Map<String, Object> taskFilesOf(Long taskId)
    {
        return devTaskQueryHandler.taskFilesOf(taskId);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchDispatchableFiles(String keyword,
    String groupCode)
    {
        return devTaskQueryHandler.searchDispatchableFiles(keyword, groupCode);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.vo.DevAssignVo> searchArchivedByProject(String projectId,
    String excludeFileId)
    {
        return devTaskQueryHandler.searchArchivedByProject(projectId, excludeFileId);
    }

    @Override
    public java.util.List<String> listRequirementPrefill(String fileId, String lineType)
    {
        return devTaskQueryHandler.listRequirementPrefill(fileId, lineType);
    }

    @Override
    public java.util.Map<String, Object> prefillRequirementDetail(String fileId, String lineType)
    {
        return devTaskQueryHandler.prefillRequirementDetail(fileId, lineType);
    }

    @Override
    public java.util.List<SysDevTask> listPendingUpperVerify()
    {
        return devTaskQueryHandler.listPendingUpperVerify();
    }

    @Override
    public AjaxResult reassignProcess(String processId, Long devUserId, String remark)
    {
        return devTaskUpdateHandler.reassignProcess(processId, devUserId, remark);
    }

    @Override
    public java.io.File generateTaskDoc(Long taskId, String kind, String dir)
    {
        return devTaskDocHandler.generateTaskDoc(taskId, kind, dir);
    }

    @Override
    public AjaxResult sleepTask(Long taskId)
    {
        return devTaskUpdateHandler.sleepTask(taskId);
    }

    @Override
    public AjaxResult wakeTask(Long taskId)
    {
        return devTaskUpdateHandler.wakeTask(taskId);
    }

    @Override
    public java.util.List<SysDevTask> listSleepingTasks(String keyword)
    {
        return sysDevTaskMapper.selectSleepingTasks(keyword);
    }
}
