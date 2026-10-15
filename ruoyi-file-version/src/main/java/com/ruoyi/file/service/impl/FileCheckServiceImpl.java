package com.ruoyi.file.service.impl;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.SysFileCheck;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.mapper.SysFileCheckMapper;
import com.ruoyi.file.service.IFileCheckService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.IFileVersionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.util.Date;
import java.util.List;

/**
 * 上传审核服务实现
 *
 * @author ruoyi
 */
@Service
public class FileCheckServiceImpl implements IFileCheckService
{
    private static final Logger log = LoggerFactory.getLogger(FileCheckServiceImpl.class);

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private SysFileCheckMapper sysFileCheckMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult check(String fileId, String checkResult, String remark)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return AjaxResult.error("文件ID不能为空");
        }
        if (!RESULT_PASS.equals(checkResult) && !RESULT_REJECT.equals(checkResult))
        {
            return AjaxResult.error("审核结果不合法");
        }
        // 审核意见必填，后端兜底校验
        if (StringUtils.isEmpty(remark))
        {
            return AjaxResult.error("审核意见不能为空");
        }

        ReqActionEnum action = RESULT_PASS.equals(checkResult)
                ? ReqActionEnum.CHECK_PASS
                : ReqActionEnum.CHECK_REJECT;

        /* 文件级已归档且存在待审核版本时，走版本级审核 */
        FileManage currentFile = fileManageMapper.selectFileManageById(fileId);
        boolean fileAlreadyArchived = currentFile != null
                && ReqStatusEnum.isArchivedOrAbove(currentFile.getAuditStatus());

        List<FileVersion> pendingVersions = fileVersionMapper.selectPendingVersionListByFileId(fileId);
        if (fileAlreadyArchived && pendingVersions != null && !pendingVersions.isEmpty())
        {
            return checkVersion(pendingVersions.get(0), checkResult, remark, action);
        }

        // 状态流转：合法性校验（仅 10 待审核可审）、CAS 并发保护、业务日志；失败则直接返回
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, action, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        /* 文件级流转后，将待审核版本同步为相同状态 */
        if (pendingVersions != null)
        {
            for (FileVersion pv : pendingVersions)
            {
                fileVersionMapper.updateVersionAuditStatus(pv.getVersionId(), action.getTo().getCode());
            }
        }

        // 追加一行审核记录；同一需求多轮审核累积多行
        SysFileCheck record = new SysFileCheck();
        record.setCheckId(IdUtil.getSnowflakeNextIdStr());
        record.setFileId(fileId);
        record.setCheckResult(checkResult);
        record.setCheckRemark(remark);
        record.setBeforeStatus(action.getFrom().getCode());
        record.setAfterStatus(action.getTo().getCode());
        record.setCheckBy(SecurityUtils.getUsername());
        record.setCheckByName(currentNickName());
        record.setCheckTime(new Date());
        record.setCreateBy(SecurityUtils.getUsername());
        sysFileCheckMapper.insertCheck(record);

        // 驳回时删除附件物理文件（不影响重复上传校验，该校验依据 sys_file 记录）
        if (RESULT_REJECT.equals(checkResult))
        {
            removePhysicalFiles(fileId);
        }

        return AjaxResult.success(RESULT_PASS.equals(checkResult) ? "审核通过" : "已驳回");
    }

    @Override
    public List<SysFileCheck> listByFileId(String fileId)
    {
        return sysFileCheckMapper.selectByFileId(fileId);
    }

    /**
     * 审核版本：版本级状态置为 30 通过 / 20 驳回，文件级状态不变，
     * 并写入审核记录与业务日志；驳回时删除该版本的物理文件。
     *
     * @param version     待审核的版本
     * @param checkResult 审核结果：1 通过 / 2 驳回
     * @param remark      审核意见
     * @param action      流转动作（用于取前后状态与日志类型）
     * @return 结果
     */
    private AjaxResult checkVersion(FileVersion version, String checkResult, String remark, ReqActionEnum action)
    {
        boolean pass = RESULT_PASS.equals(checkResult);
        // 版本级目标状态：通过 = 30 审核通过（等待归档），驳回 = 20 已驳回
        String targetStatus = pass
                ? ReqStatusEnum.PASSED.getCode()
                : ReqStatusEnum.REJECTED.getCode();

        fileVersionMapper.updateVersionAuditStatus(version.getVersionId(), targetStatus);

        // 审核记录：带 versionId，使时间线能区分「审的是哪个版本」
        SysFileCheck record = new SysFileCheck();
        record.setCheckId(IdUtil.getSnowflakeNextIdStr());
        record.setFileId(version.getFileId());
        record.setVersionId(version.getVersionId());
        record.setCheckResult(checkResult);
        record.setCheckRemark(remark);
        record.setBeforeStatus(ReqStatusEnum.PENDING.getCode());
        record.setAfterStatus(targetStatus);
        record.setCheckBy(SecurityUtils.getUsername());
        record.setCheckByName(currentNickName());
        record.setCheckTime(new Date());
        record.setCreateBy(SecurityUtils.getUsername());
        sysFileCheckMapper.insertCheck(record);

        // 业务日志（文件级）
        FileManage fileManage = fileManageMapper.selectFileManageById(version.getFileId());
        if (fileManage != null)
        {
            fileOperLogService.insertFileOperLog(fileManage, action.getOperType(),
                    version.getVersionId(), version.getVersionNumber(),
                    (pass ? "新版本审核通过：" : "新版本审核驳回：") + remark,
                    ReqStatusEnum.PENDING.getCode(), targetStatus);
        }

        // 驳回时删除该版本的物理文件
        if (!pass)
        {
            removeFileQuietly(version.getFilePath());
        }

        return AjaxResult.success(pass ? "新版本审核通过，等待归档" : "新版本已驳回");
    }

    /**
     * 删除单个物理文件（吞异常，仅记日志）
     */
    private void removeFileQuietly(String path)
    {
        if (StringUtils.isEmpty(path))
        {
            return;
        }
        try
        {
            java.io.File f = new java.io.File(path);
            if (f.exists() && !f.delete())
            {
                log.warn("删除物理文件失败（可能被占用）：{}", path);
            }
        }
        catch (Exception e)
        {
            log.warn("删除物理文件异常：{}，原因：{}", path, e.getMessage());
        }
    }

    @Override
    public SysFileCheck latestByFileId(String fileId)
    {
        return sysFileCheckMapper.selectLatestByFileId(fileId);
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

    /**
     * 当前登录用户昵称（用于冗余存储审核人）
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
     * 删除某需求全部版本的物理文件；逐个吞掉异常只记日志。
     *
     * @param fileId 文件ID
     */
    private void removePhysicalFiles(String fileId)
    {
        List<FileVersion> versions;
        try
        {
            versions = fileVersionService.selectFileVersionByFileId(fileId);
        }
        catch (Exception e)
        {
            log.warn("驳回时查询需求版本失败，跳过物理文件删除：fileId={}，原因：{}", fileId, e.getMessage());
            return;
        }
        if (versions == null || versions.isEmpty())
        {
            return;
        }
        for (FileVersion version : versions)
        {
            String path = version.getFilePath();
            if (StringUtils.isEmpty(path))
            {
                continue;
            }
            try
            {
                File physicalFile = new File(path);
                if (!physicalFile.exists())
                {
                    continue;
                }
                if (physicalFile.delete())
                {
                    log.info("驳回时已删除物理文件：{}", path);
                }
                else
                {
                    log.warn("驳回时删除物理文件失败（文件可能被占用）：{}", path);
                }
            }
            catch (Exception e)
            {
                log.warn("驳回时删除物理文件异常：{}，原因：{}", path, e.getMessage());
            }
        }
    }
}
