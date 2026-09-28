package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.FileInfo;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqEditService;
import com.ruoyi.file.service.IFileReqFlowService;
import com.ruoyi.file.service.IFileVersionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.Date;
import java.util.List;

/**
 * 需求修改服务实现
 * <p>
 * 仅在 10 待审核 / 20 已驳回 状态下允许修改，详见 {@link IFileReqEditService}。
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileReqEditServiceImpl implements IFileReqEditService
{
    /** 商务角色标识 */
    private static final String ROLE_BUSSINESS = "bussiness";

    /** 技术角色标识 */
    private static final String ROLE_TECH = "tech";

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult submitChange(MultipartFile file, String fileId, List<String> tags, String remark)
    {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        AjaxResult guard = checkEditable(fileManage);
        if (guard != null)
        {
            return guard;
        }

        String status = fileManage.getAuditStatus();
        boolean needResubmit = ReqStatusEnum.REJECTED.getCode().equals(status);
        boolean hasFile = file != null && !file.isEmpty();

        // 已驳回必须换附件：驳回时物理文件已被删除（T7 设计），
        // 不换附件就提交会得到「状态可下载但文件不存在」的记录
        if (needResubmit && !hasFile)
        {
            return AjaxResult.error("该需求已被驳回，请重新选择文件并上传替换后再提交");
        }

        /*
         * 同系列版本查重（2026-09-28）：与「流程发起」走**同一个方法**。
         *
         * 重新提交是最容易把同一个版本再塞一遍的入口 —— 被驳回后重传、
         * 或者别人已经传过同名的同一版本。两个入口各写一份判定的话，
         * 迟早变成「发起时拦得住、重新提交时拦不住」。
         *
         * 第二个参数传 **fileId 自己**：重新提交时文件名根本不会变，
         * 不排除自己就会命中自身，一提交就被拒。
         * 放在替换附件**之前**：被拦时一行数据都不用动。
         */
        AjaxResult duplicated = fileManageService.checkSeriesDuplicate(fileManage.getFileName(), fileId);
        if (duplicated != null)
        {
            return duplicated;
        }

        // 1. 标签（null 表示本次不改；空列表表示清空）
        if (tags != null)
        {
            fileManageService.saveFileTags(fileId, tags);
            fileManage.setTags(tags);
            fileOperLogService.insertFileOperLog(fileManage, "set_tag", null, null,
                    "修改需求标签：" + (tags.isEmpty() ? "（清空）" : String.join(",", tags)));
        }

        // 2. 附件（物理文件写入在事务内，旧文件删除延后到提交后）
        if (hasFile)
        {
            AjaxResult replaceResult = replaceFile(file, fileId);
            if (!isSuccess(replaceResult))
            {
                return replaceResult;
            }
        }

        // 3. 已驳回：流转回待审核；待审核提交后状态不变，继续等待审核
        if (needResubmit)
        {
            // changeStatus 内部会把 remark 写进 sys_file_oper_log（writeFlowLog）
            AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.RESUBMIT, remark);
            if (!isSuccess(flowResult))
            {
                return flowResult;
            }
            return AjaxResult.success("已提交，需求回到「待审核」状态");
        }

        /*
         * 待审核态的修改（2026-09-28 补）：
         * 这条路径没有状态流转，也就不会经过 changeStatus ——
         * 于是 remark 原本会在这里被**静默丢弃**（前端填了、后端收下了、然后没人用）。
         * 补一条操作日志：修改备注与「换了附件」这件事都留在时间线上，
         * 审核处理时能看到提交人这次到底改了什么。
         *
         * oper_type 用 edit_req（非状态机动作，所以不用 ReqActionEnum）；
         * 时间线已把它纳入非公共范围的白名单。
         */
        fileOperLogService.insertFileOperLog(fileManage, "edit_req", null, null,
                StringUtils.isNotEmpty(remark) ? remark : (hasFile ? "替换附件" : "修改需求"),
                null, null);

        return AjaxResult.success("修改已提交，继续等待审核");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult replaceFile(MultipartFile file, String fileId)
    {
        if (file == null || file.isEmpty())
        {
            return AjaxResult.error("请选择要上传的附件");
        }
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        AjaxResult guard = checkEditable(fileManage);
        if (guard != null)
        {
            return guard;
        }

        try
        {
            FileVersion currentVersion = fileVersionService.selectCurrentVersionByFileId(fileId);
            if (currentVersion == null)
            {
                return AjaxResult.error("当前文件没有可用版本，无法替换附件");
            }

            // 1. 上传新物理文件。沿用原文件所在目录，避免因目录规则变化导致新旧位置不一致
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);
            String oldPath = StringUtils.isNotEmpty(currentVersion.getFilePath())
                    ? currentVersion.getFilePath()
                    : fileManage.getFilePath();
            if (StringUtils.isEmpty(oldPath))
            {
                return AjaxResult.error("原文件路径缺失，无法替换附件");
            }
            String uploadDirPath = FilenameUtils.getFullPath(oldPath);
            String extSuffix = StringUtils.isEmpty(fileInfo.getExtension()) ? "" : "." + fileInfo.getExtension();
            String newFileName = fileInfo.getBaseName() + "_" + fileInfo.getTimestamp() + "_0001" + extSuffix;
            FileUploadUtils.upload(uploadDirPath, file, newFileName);

            String dir = uploadDirPath.endsWith("/") || uploadDirPath.endsWith("\\")
                    ? uploadDirPath : uploadDirPath + "/";
            String newFilePath = dir + newFileName;

            // 2. 旧物理文件的删除【延后到事务提交后】。
            //    若在事务内删除而后续步骤失败回滚，数据库会指回旧路径、
            //    但旧文件已不在 —— 现有可用附件直接丢失。
            //    改为提交成功后删：回滚时旧文件完好，最坏只残留一个新文件（孤儿）。
            registerPhysicalFileSwap(oldPath, newFilePath);

            // 3. 更新版本记录（当前版本才是列表展示与下载的依据）
            //    注意：这里必须用 updateVersionFileInfo —— 通用的 updateFileVersion
            //    的 set 子句不含 file_name / original_name，用它改名不会生效。
            currentVersion.setFileName(newFileName);
            currentVersion.setOriginalName(fileInfo.getFullFileName());
            currentVersion.setFilePath(newFilePath);
            currentVersion.setFileSize(fileInfo.getSize());
            fileVersionService.updateVersionFileInfo(currentVersion);

            // 4. 同步主表：文件名、大小、物理路径
            FileManage update = new FileManage();
            update.setFileId(fileId);
            update.setFileName(fileInfo.getFullFileName());
            update.setFileType(fileInfo.getExtension());
            update.setFileSize(fileInfo.getSize());
            update.setFilePath(newFilePath);
            update.setUpdateBy(SecurityUtils.getUsername());
            update.setUpdateTime(new Date());
            fileManageMapper.updateFileManage(update);

            // 5. 写业务日志。日志需要完整展示信息，故在内存对象上补齐变更后的字段
            //    （不直接传 update 对象 —— 它只有 fileId/文件名/大小/路径，缺项目名与目录）
            fileManage.setFileName(fileInfo.getFullFileName());
            fileManage.setFileSize(fileInfo.getSize());
            fileOperLogService.insertFileOperLog(fileManage, "replace_file", currentVersion.getVersionId(),
                    currentVersion.getVersionNumber(), "替换需求附件：" + fileInfo.getFullFileName());

            return AjaxResult.success("附件替换成功");
        }
        catch (Exception e)
        {
            log.error("替换需求附件失败：fileId={}", fileId, e);
            return AjaxResult.error("附件替换失败：" + e.getMessage());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateTags(String fileId, List<String> tags)
    {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        AjaxResult guard = checkEditable(fileManage);
        if (guard != null)
        {
            return guard;
        }
        fileManageService.saveFileTags(fileId, tags);
        // 写业务日志（标签为字典键，日志里保存原始值并与现有 set_tag 日志格式保持一致）
        fileManage.setTags(tags);
        fileOperLogService.insertFileOperLog(fileManage, "set_tag", null, null,
                "修改需求标签：" + (tags == null || tags.isEmpty() ? "（清空）" : String.join(",", tags)));
        return AjaxResult.success("标签修改成功");
    }

    @Override
    public AjaxResult resubmit(String fileId, String remark)
    {
        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        AjaxResult guard = checkEditable(fileManage);
        if (guard != null)
        {
            return guard;
        }
        // 只有「已驳回」才需要重新提交；「待审核」状态直接改内容即可，无需流转
        if (!ReqStatusEnum.REJECTED.getCode().equals(fileManage.getAuditStatus()))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(fileManage.getAuditStatus())
                    + "」，无需重新提交");
        }
        // 复用状态机：20 → 10，同时写 sys_file_oper_log（含流转前后状态）
        return fileReqFlowService.changeStatus(fileId, ReqActionEnum.RESUBMIT, remark);
    }

    /**
     * 修改前的统一校验：状态必须是 10 待审核 / 20 已驳回，且当前用户有权修改。
     *
     * @param fileManage 需求记录
     * @return 校验不通过时返回错误结果；通过返回 null
     */
    private AjaxResult checkEditable(FileManage fileManage)
    {
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持该操作");
        }
        if ("1".equals(fileManage.getDeleteFlag()))
        {
            return AjaxResult.error("需求已作废，无法修改");
        }
        String status = fileManage.getAuditStatus();
        if (!ReqStatusEnum.PENDING.getCode().equals(status)
                && !ReqStatusEnum.REJECTED.getCode().equals(status))
        {
            return AjaxResult.error("当前状态为「" + ReqStatusEnum.labelOf(status) + "」，不允许修改");
        }
        if (!canEdit(fileManage))
        {
            return AjaxResult.error("无权修改该需求（商务角色只能修改本人上传的需求）");
        }
        return null;
    }

    /**
     * 修改权限：管理员、技术可改全部；商务只能改本人上传的
     */
    private boolean canEdit(FileManage fileManage)
    {
        if (SecurityUtils.isAdmin())
        {
            return true;
        }
        if (SecurityUtils.hasRole(ROLE_TECH))
        {
            return true;
        }
        if (SecurityUtils.hasRole(ROLE_BUSSINESS))
        {
            return SecurityUtils.getUsername().equals(fileManage.getCreateBy());
        }
        return false;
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
     * 登记「新文件已写入、旧文件延后删除」的物理文件替换。
     * <p>
     * 数据库能随事务回滚，文件系统不能。这里的取舍是：
     * <ul>
     *     <li><b>提交成功</b> → 删除旧文件；</li>
     *     <li><b>事务回滚</b> → 删除新写入的文件，旧文件保持不动。</li>
     * </ul>
     * 两个分支都是 best-effort：删除失败只记日志，不影响业务流程。
     * 最坏情况是残留一个孤儿文件（浪费磁盘），而不是丢失可用附件。
     *
     * @param oldPath 替换前的物理路径
     * @param newPath 替换后的物理路径
     */
    private void registerPhysicalFileSwap(String oldPath, String newPath)
    {
        if (oldPath == null || oldPath.equals(newPath))
        {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive())
        {
            // 没有事务上下文（理论上不会走到），退化为立即删除，保持原有行为
            removePhysicalFileQuietly(oldPath);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCommit()
            {
                removePhysicalFileQuietly(oldPath);
            }

            @Override
            public void afterCompletion(int status)
            {
                if (status != TransactionSynchronization.STATUS_COMMITTED)
                {
                    removePhysicalFileQuietly(newPath);
                }
            }
        });
    }

    /**
     * 删除物理文件。文件系统操作无法随事务回滚，因此吞掉异常只记日志
     */
    private void removePhysicalFileQuietly(String path)
    {
        try
        {
            File physicalFile = new File(path);
            if (physicalFile.exists())
            {
                if (physicalFile.delete())
                {
                    log.info("替换附件时已删除旧物理文件：{}", path);
                }
                else
                {
                    log.warn("替换附件时删除旧物理文件失败（文件可能被占用）：{}", path);
                }
            }
        }
        catch (Exception e)
        {
            log.warn("替换附件时删除旧物理文件异常：{}，原因：{}", path, e.getMessage());
        }
    }
}
