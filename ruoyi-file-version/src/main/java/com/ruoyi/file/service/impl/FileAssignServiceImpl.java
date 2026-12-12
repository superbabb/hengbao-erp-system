package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.vo.MyTaskVo;
import com.ruoyi.file.domain.vo.ReqReportVo;
import com.ruoyi.file.service.IFileAssignService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 需求派发服务实现
 * @author ruoyi
 */
@Service
public class FileAssignServiceImpl implements IFileAssignService
{
    @Autowired
    private AssignGroupHandler assignGroupHandler;

    @Autowired
    private AssignProcessHandler assignProcessHandler;

    @Autowired
    private AssignReworkHandler assignReworkHandler;

    @Autowired
    private AssignTerminateHandler assignTerminateHandler;

    @Autowired
    private AssignQueryHandler assignQueryHandler;

    @Autowired
    private AssignComboHandler assignComboHandler;

    @Override
    public AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark,
                                     List<String> requirementList)
    {
        return assignGroupHandler.assignToGroups(fileId, groupCodes, remark, requirementList);
    }

    @Override
    public AjaxResult assignComboToGroup(String comboId, String groupCode, String remark)
    {
        return assignComboHandler.assignComboToGroup(comboId, groupCode, remark);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignComboWithGroups(String comboId, List<String> groupCodes, String remark)
    {
        return assignComboHandler.assignComboWithGroups(comboId, groupCodes, remark);
    }

    @Override
    public List<com.ruoyi.file.domain.vo.ComboAssignVo> listMyAssignedCombos(String keyword)
    {
        return assignComboHandler.listMyAssignedCombos(keyword);
    }

    @Override
    public List<com.ruoyi.file.domain.vo.ComboAssignVo> listCombosOfFile(String fileId)
    {
        return assignComboHandler.listCombosOfFile(fileId);
    }

    @Override
    public List<SysUser> listDevUsers(String groupCode)
    {
        return assignQueryHandler.listDevUsers(groupCode);
    }

    @Override
    public List<FileDevProcess> listProcesses(String fileId)
    {
        return assignQueryHandler.listProcesses(fileId);
    }

    @Override
    public List<FileAssign> listByFileId(String fileId)
    {
        return assignQueryHandler.listByFileId(fileId);
    }

    @Override
    public List<MyTaskVo> listMyTasks(String status)
    {
        return assignQueryHandler.listMyTasks(status);
    }

    @Override
    public AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark,
                                      String packageName, java.util.List<String> svnUrls,
                                      String industrialCode)
    {
        return assignProcessHandler.completeProcess(processId, attachFile, remark, packageName, svnUrls,
                industrialCode);
    }

    @Override
    public AjaxResult verifyProcess(String processId, boolean pass, String remark)
    {
        return assignProcessHandler.verifyProcess(processId, pass, remark);
    }

    @Override
    public AjaxResult tryFinish(String fileId, String remark)
    {
        return assignProcessHandler.tryFinish(fileId, remark);
    }

    @Override
    public void recalcTaskClose(Long taskId)
    {
        assignProcessHandler.recalcTaskClose(taskId);
    }

    @Override
    public java.util.List<FileDevProcess> listProcessesByTask(Long taskId)
    {
        return assignQueryHandler.listProcessesByTask(taskId);
    }

    @Override
    public Map<String, Object> listMyDispatcherTasks()
    {
        return assignQueryHandler.listMyDispatcherTasks();
    }

    @Override
    public AjaxResult reassignStaff(String assignId, Long newDevUserId, String remark)
    {
        return assignReworkHandler.reassignStaff(assignId, newDevUserId, remark);
    }

    @Override
    public AjaxResult reworkLine(String assignId, String fromProcessId, Long newDevUserId, String remark)
    {
        return assignReworkHandler.reworkLine(assignId, fromProcessId, newDevUserId, remark);
    }

    @Override
    public AjaxResult reworkTask(Long taskId, String fromProcessCode, Long newDevUserId, String remark)
    {
        return assignReworkHandler.reworkTask(taskId, fromProcessCode, newDevUserId, remark);
    }

    @Override
    public AjaxResult reworkIndustrialProcess(Long taskId, String processCode,
                                              Long newDevUserId, String remark)
    {
        return assignReworkHandler.reworkIndustrialProcess(taskId, processCode, newDevUserId, remark);
    }

    @Override
    public ReqReportVo getReqReport(String fileId, String taskId)
    {
        return assignQueryHandler.getReqReport(fileId, taskId);
    }

    @Override
    public FileDevProcess getProcessById(String processId)
    {
        return assignQueryHandler.getProcessById(processId);
    }

    @Override
    public com.ruoyi.file.domain.FileDevProcessHist getArchivedProcessById(String processId)
    {
        return assignQueryHandler.getArchivedProcessById(processId);
    }

    @Override
    public java.util.List<com.ruoyi.file.domain.FileDevProcessHist> listProcessHistory(Long taskId)
    {
        return assignQueryHandler.listProcessHistory(taskId);
    }

    @Override
    public java.util.List<java.util.Map<String, Object>> listDataGroupLines(String done)
    {
        return assignQueryHandler.listDataGroupLines(done);
    }

    @Override
    public AjaxResult closePendingDispatch(String assignId, String remark)
    {
        return assignTerminateHandler.closePendingDispatch(assignId, remark);
    }

    @Override
    public AjaxResult terminateLine(String assignId, String lineType, String remark)
    {
        return assignTerminateHandler.terminateLine(assignId, lineType, remark);
    }
}
