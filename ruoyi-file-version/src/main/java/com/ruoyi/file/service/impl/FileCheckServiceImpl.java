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
        // 审核意见必填：前端会校验，后端再兜底一次（需求文档明确要求）
        if (StringUtils.isEmpty(remark))
        {
            return AjaxResult.error("审核意见不能为空");
        }

        ReqActionEnum action = RESULT_PASS.equals(checkResult)
                ? ReqActionEnum.CHECK_PASS
                : ReqActionEnum.CHECK_REJECT;

        /*
         * T28：先判断是否存在「待审核的**版本**」—— 但**仅限文件级已归档的情况**。
         *
         * 已归档需求提交新版本后，新版本（audit_status = 10）承载审核状态，
         * 而文件级状态保持 40。此时必须审**版本**，不能走下面的文件级流转
         * （文件级 CAS 要求当前为 10，而它现在是 40，会直接报「状态不符」）。
         *
         * 但不能只看「有没有待审核的版本」—— 首次提交的需求**也有一条版本记录**
         * （saveFileVersion 建的，状态同样是 10）。之前的注释误以为
         * “首次提交没有版本级待审核记录”，于是新需求被误当成“归档需求的新版本”
         * 走入 checkVersion：**只改版本级、文件级停在 10**，后续归档也拦不住，
         * 结果是审核中心显示已归档、项目下载列表却看不到、派发又报“文件待审核”。
         *
         * 判据改为：**文件级已归档** + 存在待审核版本 → 才是 T28 的新版本审核。
         */
        FileManage currentFile = fileManageMapper.selectFileManageById(fileId);
        boolean fileAlreadyArchived = currentFile != null
                && ReqStatusEnum.isArchivedOrAbove(currentFile.getAuditStatus());

        List<FileVersion> pendingVersions = fileVersionMapper.selectPendingVersionListByFileId(fileId);
        if (fileAlreadyArchived && pendingVersions != null && !pendingVersions.isEmpty())
        {
            return checkVersion(pendingVersions.get(0), checkResult, remark, action);
        }

        // 状态流转：合法性校验（仅 10 待审核可审）、CAS 并发保护、业务日志，均在此完成。
        // 若状态不符或已被并发修改，这里直接返回失败，不再写审核记录。
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, action, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        /*
         * 版本级同步（2026-09-18 加）。
         *
         * 刚才上面把“新需求”从版本级分流里放回来了，但它的版本记录（saveFileVersion 建的）
         * 状态还是 10 —— 不同步的话，审核中心的「待审核」Tab 会永远显示这张需求，
         * 归档时也会被 selectPassedVersionListByFileId 再次误判成“新版本”。
         * 文件级走到哪，它对应的版本就跟到哪。
         */
        if (pendingVersions != null)
        {
            for (FileVersion pv : pendingVersions)
            {
                fileVersionMapper.updateVersionAuditStatus(pv.getVersionId(), action.getTo().getCode());
            }
        }

        // 追加一行审核记录。同一需求多轮审核会累积多行，历史不丢
        // （驳回后修改并重新提交，再次审核时再追加新行）。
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

        // 驳回：删除附件物理文件（需求文档要求）。
        // 目的：① 未通过审核的内容不应继续留存于服务器；② 为 T8「修改需求」替换附件铺路，避免遗留孤儿文件。
        // 注意：这**不能**解除重复上传校验 —— 该校验依据 sys_file 记录（findExistingFile），与磁盘无关；
        // 「重新提交」由 T8 在 20 状态下替换附件完成，不走普通上传入口。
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
     * 审核「版本」——T28：已归档需求提交的新版本。
     * <p>
     * 与文件级审核的区别：
     * <ul>
     *     <li>状态流转发生在版本级（10 → 30 通过 / 10 → 20 驳回），
     *         复用与文件级一致的取值，不再经 CAS（待审核版本由前面的查询确定）；</li>
     *     <li><b>文件级状态不动</b> —— 归档需求保持 40，项目下载页仍展示旧版本；</li>
     *     <li>新版本要成为当前版本，需等**归档**动作（见 T28-b 的归档分支）。</li>
     * </ul>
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

        // 业务日志（文件级），保证时间线与操作记录不断链
        FileManage fileManage = fileManageMapper.selectFileManageById(version.getFileId());
        if (fileManage != null)
        {
            fileOperLogService.insertFileOperLog(fileManage, action.getOperType(),
                    version.getVersionId(), version.getVersionNumber(),
                    (pass ? "新版本审核通过：" : "新版本审核驳回：") + remark,
                    ReqStatusEnum.PENDING.getCode(), targetStatus);
        }

        // 驳回：删除该版本的物理文件（与文件级驳回口径一致）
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
     * 删除某需求全部版本的物理文件。
     * <p>
     * 文件系统操作无法随数据库事务回滚，因此这里逐个吞掉异常只记日志：
     * 即使删除失败，「已驳回」的状态流转也必须生效，残留文件留待后续清理。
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
