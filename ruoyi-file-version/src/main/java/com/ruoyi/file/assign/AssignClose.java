package com.ruoyi.file.assign;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysDevTaskMapper;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.impl.AssignSupport;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 关闭尚未建任务的组级派发。失败抛 {@link ServiceException}，由调用方转成 AjaxResult。
 */
@Slf4j
@Component
public class AssignClose
{
    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private SysDevTaskMapper sysDevTaskMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private AssignSupport support;

    @Transactional(rollbackFor = Exception.class)
    public String close(String assignId, String remark)
    {
        log.info("[AssignSvc] ===== closePendingDispatch 关闭派发开始 ===== assignId={} 用户={}",
                assignId, support.curUserBrief());
        if (StringUtils.isEmpty(assignId))
        {
            throw new ServiceException("派发记录不能为空");
        }
        FileAssign assign = fileAssignMapper.selectFileAssignById(assignId);
        if (assign == null)
        {
            throw new ServiceException("派发记录不存在，请刷新后重试");
        }
        if (!AssignSupport.LEVEL_GROUP.equals(assign.getAssignLevel()))
        {
            throw new ServiceException("只能关闭组级派发");
        }
        if ("1".equals(assign.getCloseFlag()))
        {
            throw new ServiceException("本次派发已关闭，请刷新列表");
        }
        DevGroupEnum group = DevGroupEnum.of(assign.getGroupCode());
        if (group == null)
        {
            throw new ServiceException("无效的开发组：" + assign.getGroupCode());
        }
        if (!SecurityUtils.isAdmin() && !SecurityUtils.hasRole(group.getDispatcherRole()))
        {
            throw new ServiceException("你不是「" + group.getLabel() + "」的派发人员，不能关闭该派发");
        }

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

        for (String fid : fileIds)
        {
            if (sysDevTaskMapper.countTaskByFileAndGroup(fid, assign.getGroupCode()) > 0)
            {
                throw new ServiceException("该需求已建任务，请用终止");
            }
        }

        String closeBy = SecurityUtils.getUsername();
        String closeByName = support.currentNickName();
        int closed = 0;
        int reverted = 0;
        for (String fid : fileIds)
        {
            FileAssign query = new FileAssign();
            query.setFileId(fid);
            query.setGroupCode(assign.getGroupCode());
            query.setAssignLevel(AssignSupport.LEVEL_GROUP);
            List<FileAssign> rows = fileAssignMapper.selectFileAssignList(query);
            int closedOfFile = 0;
            if (rows != null)
            {
                for (FileAssign r : rows)
                {
                    if ("1".equals(r.getCloseFlag()))
                    {
                        continue;
                    }
                    List<FileAssign> lines = fileAssignMapper.selectLineAssigns(fid, r.getAssignId());
                    if (lines != null && !lines.isEmpty())
                    {
                        throw new ServiceException("该派发下有工序在进行中");
                    }
                    closedOfFile += fileAssignMapper.closeGroupAssign(r.getAssignId(),
                            closeBy, closeByName, remark);
                }
            }
            if (closedOfFile == 0)
            {
                continue;
            }
            closed += closedOfFile;

            String logRemark = group.getLabel() + "：本次派发作废"
                    + (StringUtils.isEmpty(remark) ? "" : "；原因：" + remark);
            boolean revertedThis = false;
            if (fileAssignMapper.countOpenGroupAssignByFile(fid, null) == 0
                    && ReqStatusEnum.DEVELOPING.getCode().equals(fileReqFlowService.getStatus(fid)))
            {
                AjaxResult flowResult = fileReqFlowService.changeStatus(fid,
                        ReqActionEnum.CLOSE_ASSIGN, logRemark);
                if (!support.isSuccess(flowResult))
                {
                    Object msg = flowResult == null ? null : flowResult.get(AjaxResult.MSG_TAG);
                    throw new ServiceException(msg == null ? "操作失败" : String.valueOf(msg));
                }
                reverted++;
                revertedThis = true;
            }

            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (!revertedThis && fm != null)
            {
                fileOperLogService.insertFileOperLog(fm, ReqActionEnum.CLOSE_ASSIGN.getOperType(),
                        null, null, logRemark, null, null);
            }
        }

        if (closed == 0)
        {
            throw new ServiceException("没有可关闭的派发记录，请刷新后重试");
        }
        log.info("[AssignSvc]   已关闭 {} 条组级派发，涉及 {} 张表，{} 张退回已归档",
                closed, fileIds.size(), reverted);
        return "已关闭「" + group.getLabel() + "」的派发";
    }
}
