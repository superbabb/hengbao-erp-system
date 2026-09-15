package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileAssignMapper;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileAssignService;
import com.ruoyi.file.service.IFileReqFlowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 需求派发服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileAssignServiceImpl implements IFileAssignService
{
    /** 线路：系统线 */
    private static final String LINE_SYSTEM = "system";

    /** 线路：工业化线 */
    private static final String LINE_INDUSTRIAL = "industrial";

    /** 派发层级：组级 */
    private static final String LEVEL_GROUP = "group";

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileAssignMapper fileAssignMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignToGroup(String fileId, String lineType, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("需求ID不能为空");
        }
        if (!isValidLine(lineType))
        {
            return AjaxResult.error("请选择开发线路（系统线或工业化线）");
        }

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持派发");
        }

        // 同一线路不可重复派发到组（返工走的是 rework 层级，不占用本条判定）
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        query.setLineType(lineType);
        if (fileAssignMapper.selectLatestGroupAssign(query) != null)
        {
            return AjaxResult.error("该需求已派发到「" + lineLabel(lineType) + "」，请勿重复派发");
        }

        // 状态处理：首次派发 40 → 50；已派发过一条线时已是 50，派第二条线无需再流转
        String currentStatus = fileReqFlowService.getStatus(fileId);
        if (ReqStatusEnum.ARCHIVED.getCode().equals(currentStatus))
        {
            AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ASSIGN, remark);
            if (!isSuccess(flowResult))
            {
                return flowResult;
            }
        }
        else if (!ReqStatusEnum.DEVELOPING.getCode().equals(currentStatus))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(currentStatus)
                    + "」，不可派发（仅「已归档」或「开发中」可派发）");
        }

        // 写入组级派发记录
        FileAssign assign = new FileAssign();
        assign.setAssignId(String.valueOf(IdUtil.getSnowflake().nextId()));
        assign.setFileId(fileId);
        assign.setLineType(lineType);
        assign.setAssignLevel(LEVEL_GROUP);
        assign.setAssignBy(SecurityUtils.getUsername());
        assign.setAssignByName(currentNickName());
        assign.setAssignTime(DateUtils.getNowDate());
        assign.setAssignRemark(remark);
        assign.setCreateBy(SecurityUtils.getUsername());
        fileAssignMapper.insertFileAssign(assign);

        return AjaxResult.success("已派发到「" + lineLabel(lineType) + "」");
    }

    @Override
    public List<FileAssign> listByFileId(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return java.util.Collections.emptyList();
        }
        FileAssign query = new FileAssign();
        query.setFileId(fileId);
        return fileAssignMapper.selectFileAssignList(query);
    }

    /**
     * 线路取值是否合法
     */
    private boolean isValidLine(String lineType)
    {
        return LINE_SYSTEM.equals(lineType) || LINE_INDUSTRIAL.equals(lineType);
    }

    /**
     * 线路的中文名
     */
    private String lineLabel(String lineType)
    {
        return LINE_INDUSTRIAL.equals(lineType) ? "工业化线" : "系统线";
    }

    /**
     * 当前登录用户的昵称；取不到时退化为登录名
     */
    private String currentNickName()
    {
        try
        {
            SysUser user = SecurityUtils.getLoginUser().getUser();
            return user == null || StringUtils.isEmpty(user.getNickName())
                    ? SecurityUtils.getUsername()
                    : user.getNickName();
        }
        catch (Exception e)
        {
            return SecurityUtils.getUsername();
        }
    }

    /**
     * 判断流转服务返回的结果是否成功
     */
    private boolean isSuccess(AjaxResult result)
    {
        if (result == null)
        {
            return false;
        }
        Object code = result.get(AjaxResult.CODE_TAG);
        return code != null && "200".equals(String.valueOf(code));
    }
}
