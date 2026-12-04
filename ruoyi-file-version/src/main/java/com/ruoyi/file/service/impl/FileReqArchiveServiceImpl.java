package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.SysFileMatch;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.mapper.SysFileMatchMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqArchiveService;
import com.ruoyi.file.service.IFileReqFlowService;
import cn.hutool.core.util.IdUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 需求归档服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileReqArchiveServiceImpl implements IFileReqArchiveService
{
    /** 编号前缀 */
    private static final String CODE_PREFIX = "REQ-";

    /** 日期格式（编号中段） */
    private static final String DATE_PATTERN = "yyyyMMdd";

    /** 序号位数 */
    private static final int SEQ_WIDTH = 4;

    /** 撞号重试次数 */
    private static final int MAX_RETRY = 5;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /** 目录解析、文件移动与标签读写（归档流程共用） */
    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private SysFileMatchMapper sysFileMatchMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult archive(ReqArchiveDTO dto)
    {
        if (dto == null || StringUtils.isEmpty(dto.getFileId()))
        {
            return AjaxResult.error("文件ID不能为空");
        }
        String fileId = dto.getFileId();
        String remark = dto.getRemark();
        boolean merge = StringUtils.isNotEmpty(dto.getMergeIntoFileId());

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持归档");
        }

        /* 非合并归档必须指定存放路径 */
        if (!merge && StringUtils.isEmpty(dto.getTargetPath()))
        {
            return AjaxResult.error("请指定存放路径");
        }

        /* 并入已有需求：先于版本归档分支处理 */
        if (merge)
        {
           return mergeIntoExisting(dto, fileManage);
       }

        /* 文件级已归档且存在审核通过的版本时，走版本归档（版本级 30 → 40） */
       List<FileVersion> passedVersions = fileVersionMapper.selectPassedVersionListByFileId(fileId);
       if (passedVersions != null && !passedVersions.isEmpty()
               && ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus()))
       {
           return archiveVersion(passedVersions.get(0), fileManage, remark);
       }

        if (StringUtils.isNotEmpty(fileManage.getReqCode()))
        {
            return AjaxResult.error("该需求已归档，编号为 " + fileManage.getReqCode());
        }

       /* 解析目标目录：路径必须已存在，并据此检查同名文件冲突 */
       String targetDirId = fileManageService.resolveDirectoryPath(dto.getTargetPath(),
               SecurityUtils.getUsername());
       if (StringUtils.isEmpty(targetDirId))
       {
           return AjaxResult.error("存放路径「" + dto.getTargetPath()
                   + "」不存在。请先到「项目管理」页面新建该文件夹，再回来审核。");
       }
       FileManage conflict = null;
       List<FileManage> sameName = fileManageMapper
               .selectFileManageByParentIdAndFileName(targetDirId, fileManage.getFileName());
       if (sameName != null)
       {
           for (FileManage f : sameName)
           {
               // 排除自身记录
               if (!fileId.equals(f.getFileId()))
               {
                   conflict = f;
                   break;
               }
           }
       }
       if (conflict != null)
        {
            String code = StringUtils.isNotEmpty(conflict.getReqCode())
                    ? "（需求编号 " + conflict.getReqCode() + "）" : "";
            return AjaxResult.error("目标路径下已存在同名文件「" + fileManage.getFileName() + "」" + code
                    + "。若它其实是同一需求的新版本，请改用「并入已有需求」；否则请先改文件名再归档。");
        }

        // 1. 状态流转（CAS）：并发请求中只有一个能从已审核通过走到已归档
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ARCHIVE, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        /* 文件级归档后，已通过的版本同步置为已归档 */
        if (passedVersions != null)
        {
            for (FileVersion pv : passedVersions)
            {
                fileVersionMapper.updateVersionAuditStatus(pv.getVersionId(), ReqStatusEnum.ARCHIVED.getCode());
            }
        }

        // 2. 生成并写入编号；唯一索引 uk_sys_file_req_code 冲突时换号重试
        String reqCode = null;
        for (int attempt = 0; attempt < MAX_RETRY; attempt++)
        {
            String candidate = nextReqCode();
            try
            {
                fileManageMapper.updateReqCode(fileId, candidate);
                reqCode = candidate;
                break;
            }
            catch (Exception e)
            {
                log.warn("需求编号写入冲突，重试 {}/{}，候选编号：{}", attempt + 1, MAX_RETRY, candidate);
            }
        }
        if (reqCode == null)
        {
            // 重试耗尽：抛异常回滚事务，避免出现无编号的已归档记录
            throw new RuntimeException("需求编号生成失败，请重试");
        }

        /* 3. 项目名与标签从目标目录继承 */
        // 目标目录已解析过，此处按 ID 查询
        FileManage targetDir = fileManageMapper.selectFileManageById(targetDirId);
        java.util.List<String> inheritTags = fileManageService.selectFileTags(targetDirId);

        FileManage owner = new FileManage();
        owner.setFileId(fileId);
        if (targetDir != null)
        {
            owner.setProjectName(targetDir.getProjectName());
        }
        owner.setUpdateBy(SecurityUtils.getUsername());
        owner.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(owner);
        if (inheritTags != null && !inheritTags.isEmpty())
        {
            fileManageService.saveFileTags(fileId, inheritTags);
        }

        // 4. 调整物理路径；失败时抛异常回滚该归档事务
       AjaxResult moveResult = fileManageService.moveFile(fileId, dto.getTargetPath());
       if (!isSuccess(moveResult))
       {
           throw new RuntimeException(String.valueOf(moveResult.get("msg")));
       }

        /* 5. 勾选了「标注为新文件」时建一个仅新的组（旧文件侧为空） */
        if (Boolean.TRUE.equals(dto.getMarkNewFile()))
        {
            markNewFileGroup(fileId);
        }

        AjaxResult result = AjaxResult.success("归档成功");
        result.put("reqCode", reqCode);
        return result;
    }

    /**
     * 把归档后的新文件（xls/xlsx）单独建组，match_type='3'。
     * 非 xls/xlsx 或已被占用的文件静默跳过。
     *
     * @param fileId 已归档完成的需求 file_id
     */
    private void markNewFileGroup(String fileId)
    {
        FileManage file = fileManageMapper.selectFileManageById(fileId);
        if (file == null)
        {
            return;
        }
        String type = file.getFileType() == null ? "" : file.getFileType().toLowerCase();
        if (!"xls".equals(type) && !"xlsx".equals(type))
        {
            return;
        }
        if (sysFileMatchMapper.countFileTaken(fileId) > 0)
        {
            return;
        }
        SysFileMatch match = new SysFileMatch();
        match.setMatchId(String.valueOf(IdUtil.getSnowflake().nextId()));
        match.setNewFileId(fileId);
        match.setMatchType("3");
        match.setFolderId(file.getParentId());
        match.setCreateBy(SecurityUtils.getUsername());
        sysFileMatchMapper.insert(match);
    }

    /**
     * 把源文件并入已有需求，作为它的一个新版本：沿用目标需求编号，
     * 源版本改挂到目标需求下并重排版本号，目标需求主表指向新版本，
     * 源文件记录标记为已并入（物理文件保留）；项目名与标签沿用目标需求。
     *
     * @param dto    归档入参
     * @param source 被并入的文件
     * @return 结果
     */
    private AjaxResult mergeIntoExisting(ReqArchiveDTO dto, FileManage source)
    {
        String sourceId = source.getFileId();
        String targetId = dto.getMergeIntoFileId();

        if (sourceId.equals(targetId))
        {
            return AjaxResult.error("不能并入自身");
        }

        FileManage target = fileManageMapper.selectFileManageById(targetId);
        if (target == null)
        {
            return AjaxResult.error("目标需求不存在");
        }
        if ("1".equals(target.getIsFolder()))
        {
            return AjaxResult.error("目标不是文件，无法作为新版本的归属");
        }
        /* 归属判定依据审计状态：状态为空视为已归档 */
        String targetStatus = StringUtils.isEmpty(target.getAuditStatus())
                ? ReqStatusEnum.ARCHIVED.getCode()
                : target.getAuditStatus();
        if (!ReqStatusEnum.isArchivedOrAbove(targetStatus))
        {
            return AjaxResult.error("目标需求尚未归档，无法作为新版本的归属");
        }
        if ("1".equals(target.getDeleteFlag()))
        {
            return AjaxResult.error("目标需求已作废，无法作为新版本的归属");
        }

        // 1. 取源文件的当前版本
        FileVersion sourceVersion = fileVersionMapper.selectCurrentVersionByFileId(sourceId);
        if (sourceVersion == null)
        {
            return AjaxResult.error("待归档的文件没有可用版本");
        }

        // 1.5. 重复版本检查：目标需求下已存在同名（忽略大小写）原始文件名时拒绝，
        //      包含已作废版本
        String dupName = fileVersionMapper.findDuplicateOriginalName(
                targetId, sourceVersion.getOriginalName());
        if (dupName != null)
        {
            return AjaxResult.error("该需求下已存在同名版本「" + dupName
                    + "」，不能重复上传同一份文件");
        }

        // 2. 重排版本号：目标需求的版本号独立递增
        String nextNumber = nextVersionNumber(targetId);

        // 3. 目标需求原当前版本置非当前，再把源版本改挂过来（同时置为当前）
        fileVersionMapper.updateFileVersionToNonCurrent(targetId);
        fileVersionMapper.reassignVersionToFile(sourceVersion.getVersionId(), targetId, nextNumber);
        fileVersionMapper.updateVersionAuditStatus(sourceVersion.getVersionId(),
                ReqStatusEnum.ARCHIVED.getCode());
        // 重复设置当前版本标记（reassignVersionToFile 已设置，此处兜底）
        fileVersionMapper.setVersionCurrent(sourceVersion.getVersionId(), targetId);

        // 4. 目标需求主表指向新版本
        FileManage update = new FileManage();
        update.setFileId(targetId);
        update.setFileName(sourceVersion.getOriginalName());
        update.setFilePath(sourceVersion.getFilePath());
        update.setFileSize(sourceVersion.getFileSize());
        // 主表状态同步为已归档(40)，便于新版本再次派发
        update.setAuditStatus(ReqStatusEnum.ARCHIVED.getCode());
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(update);

       /* 5. 源文件标记为已并入（delete_flag='1' + 备注），记录与物理文件保留 */
        FileManage retired = new FileManage();
        retired.setFileId(sourceId);
        retired.setDeleteFlag("1");
        retired.setRemark("已并入需求 " + target.getReqCode());
        retired.setUpdateBy(SecurityUtils.getUsername());
        retired.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(retired);

        // 6. 源文件与目标需求各记一条操作日志
        fileOperLogService.insertFileOperLog(source, "merge_out", sourceVersion.getVersionId(),
                sourceVersion.getVersionNumber(),
                "已并入需求 " + target.getReqCode()
                        + (StringUtils.isEmpty(dto.getRemark()) ? "" : "，" + dto.getRemark()));
        fileOperLogService.insertFileOperLog(target, "archive", sourceVersion.getVersionId(),
                nextNumber, "并入新版本：" + (StringUtils.isNotEmpty(sourceVersion.getOriginalName())
                        ? sourceVersion.getOriginalName() : sourceVersion.getFileName()));

        AjaxResult result = AjaxResult.success("已并入需求 " + target.getReqCode());
        result.put("reqCode", target.getReqCode());
        return result;
    }

    /**
     * 目标需求的下一个版本号：现有最大号 + 1。
     * <p>
     * 最大号为空或无法解析时，返回版本数 + 1。
     */
    private String nextVersionNumber(String targetFileId)
    {
        String max = fileVersionMapper.getMaxVersionNumberByFileId(targetFileId);
        if (StringUtils.isNotEmpty(max))
        {
            try
            {
                return String.valueOf(Integer.parseInt(max.trim()) + 1);
            }
            catch (NumberFormatException e)
            {
                log.warn("目标需求的现有版本号无法解析，改用版本数推算：{}", max);
            }
        }
        return String.valueOf(fileVersionMapper.countVersionsByFileId(targetFileId) + 1);
    }

    /**
     * 归档新版本：版本级置为已归档(40)、设为当前版本，并同步主表文件名、路径、大小，
     * 主表状态置为已归档(40)；沿用目标需求既有编号。
     *
     * @param version    审核通过待归档的版本
     * @param fileManage 所属需求
     * @param remark     备注
     * @return 结果
     */
    private AjaxResult archiveVersion(FileVersion version, FileManage fileManage, String remark)
    {
        String fileId = fileManage.getFileId();

        // 1. 版本 30 → 40
        fileVersionMapper.updateVersionAuditStatus(version.getVersionId(), ReqStatusEnum.ARCHIVED.getCode());

        // 2. 新版本设为当前版本
        fileVersionMapper.setVersionCurrent(version.getVersionId(), fileId);

        // 3. 同步主表文件名、物理路径与大小
        FileManage update = new FileManage();
        update.setFileId(fileId);
        update.setFileName(version.getOriginalName());
        update.setFilePath(version.getFilePath());
        update.setFileSize(version.getFileSize());
        /* 主表状态同步置为已归档(40)，使新版本可再次派发与开发 */
        update.setAuditStatus(ReqStatusEnum.ARCHIVED.getCode());
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(update);

        // 4. 沿用既有需求编号

        // 5. 业务日志（带 versionId，时间线可区分版本）
        fileOperLogService.insertFileOperLog(fileManage, "archive", version.getVersionId(),
                version.getVersionNumber(), "新版本归档：" + (StringUtils.isNotEmpty(version.getOriginalName())
                        ? version.getOriginalName() : version.getFileName())
                        + (StringUtils.isEmpty(remark) ? "" : "，" + remark),
                ReqStatusEnum.PASSED.getCode(), ReqStatusEnum.ARCHIVED.getCode());

        AjaxResult result = AjaxResult.success("新版本已归档");
        result.put("reqCode", fileManage.getReqCode());
        return result;
    }

    /**
     * 生成下一个编号：{@code REQ-yyyyMMdd-0001}，取当天最大编号 + 1。
     * <p>
     * 并发下可能重复，写入冲突由唯一索引拦截，由调用方重试。
     */
    private String nextReqCode()
    {
        String prefix = CODE_PREFIX + DateUtils.dateTimeNow(DATE_PATTERN) + "-";
        String maxCode = fileManageMapper.selectMaxReqCode(prefix);
        int seq = 1;
        if (StringUtils.isNotEmpty(maxCode) && maxCode.length() > prefix.length())
        {
            try
            {
                seq = Integer.parseInt(maxCode.substring(prefix.length())) + 1;
            }
            catch (NumberFormatException e)
            {
                log.warn("已有需求编号序号无法解析，从 1 重新计数：{}", maxCode);
            }
        }
        return prefix + String.format("%0" + SEQ_WIDTH + "d", seq);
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
