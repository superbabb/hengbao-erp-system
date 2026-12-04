package com.ruoyi.file.service.impl;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.file.FileUploadUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.FileInfo;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileVersionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 版本的建立与替换：上传新版本、替换已归档需求的附件。
 */
@Component
@Slf4j
public class FileVersionHandler {

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileVersionService fileVersionService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    @Autowired
    private FileSupport fileSupport;

    @Autowired
    private FileTagHandler fileTagHandler;

    // 定义时间戳格式（yyyyMMddHHmmss：年-月-日-时-分-秒，比如20260106134906）
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss");

    /**
     * 上传文件新版本
     *
     * @param file        上传的文件
     * @param fileId      文件ID
     * @param versionName 版本名称
     * @param versionDesc 版本描述
     * @param tags        新版本标签（逗号分隔；前端上传页面默认继承上一个版本的标签，上传前可修改，可为空）
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult uploadFileVersion(MultipartFile file, String fileId, String versionName, String versionDesc, String tags) {
        try {
            // 与替换归档件串行化：两者都会算版本号并挪 is_current，不锁会撞号
            fileManageMapper.lockRowByFileId(fileId);
            // 查询文件信息
            FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
            if (fileManage == null) {
                return AjaxResult.error("文件不存在");
            }

            /*
             * 需求已归档及以上(40)：新版本置待审核(10)、不设为当前版本、不改主表；
             * 需求仍在 10/20：普通版本管理，新版本立即生效并同步主表。
             */
            boolean reqNewVersion = ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus());
            // 管理员上传不进入审核流程，直接置已完成(60)
            boolean adminUpload = SecurityUtils.isAdmin();
        /* 新版本是否立即生效：仅「已归档需求提交的新版本且走审核」为 false */
        boolean effectiveNow = !reqNewVersion || adminUpload;

            /* 同一需求只允许存在一个待审核版本 */
            if (reqNewVersion && fileVersionMapper.countPendingVersionByFileId(fileId) > 0) {
                return AjaxResult.error("该需求已有待审核的新版本，请等待审核结果后再提交");
            }

            // 统计当前文件已存在的版本数量（包括已作废的）
            String maxVersionNumber = fileVersionService.getMaxVersionNumberByFileId(fileId);
            int versionCount = 0;
            if (maxVersionNumber != null && !maxVersionNumber.isEmpty()) {
                try {
                    versionCount = Integer.parseInt(maxVersionNumber);
                } catch (NumberFormatException e) {
                    versionCount = fileVersionService.countVersionsByFileId(fileId);
                }
            } else {
                versionCount = fileVersionService.countVersionsByFileId(fileId);
            }

            // 生成版本序号（4位数字，前面补0）
            int newVersionSeq = versionCount + 1;
            String versionSeq = String.format("%04d", newVersionSeq);
            // 重命名文件：拼接版本序号
            // 获取原文件的基本名称（不含后缀）和扩展名
            String originalFileName = file.getOriginalFilename();
            String baseName = FilenameUtils.getBaseName(originalFileName); // 比如"密码_20260106134906A003"
            String extension = FilenameUtils.getExtension(originalFileName); // 比如"txt"
            // 拼接版本序号生成新文件名（格式：原文件名_版本序号.后缀）
            // 示例：密码_20260106134906A003_0001.txt
            String timestamp = TIMESTAMP_FORMAT.format(new Date()); // 输出示例：20260106134906
            String newFileName = baseName + "_" + timestamp + "_" + versionSeq + "." + extension;
            // 上传并返回新文件名称

            // 上传文件路径：按照 年/月/周 层级存储
            // 2. 获取原有文件路径
            String oldFilePath = fileManage.getFilePath();
            // 3. 替换最后一个 / 之后的文件名
            String newFilePath;
            if (StringUtils.hasText(oldFilePath)) {
                // 找到最后一个/的位置
                int lastSlashIndex = oldFilePath.lastIndexOf("/");
                if (lastSlashIndex != -1) {
                    // 截取最后一个/之前的部分 + 新文件名
                    newFilePath = oldFilePath.substring(0, lastSlashIndex + 1);
                } else {
                    // 如果路径中没有/（纯文件名），直接使用新文件名
                    newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
                }
            } else {
                // 如果原路径为空，使用新文件名作为完整路径
                newFilePath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
            }
            FileUploadUtils.upload(newFilePath, file, newFileName);

            // 新版本标签：tags 非空时按逗号拆分去重，为 null 时继承文件级标签
            List<String> inheritedTags;
            if (tags != null) {
                inheritedTags = new ArrayList<>();
                for (String t : tags.split(",")) {
                    String tag = t.trim();
                    if (!tag.isEmpty() && !inheritedTags.contains(tag)) {
                        inheritedTags.add(tag);
                    }
                }
            } else {
                // 取当前版本的有效标签（需在置为非当前之前取）
                inheritedTags = fileTagHandler.selectFileTags(fileId);
            }

            // 将现有版本置为非当前版本
            // 立即生效的新版本才置为非当前
            if (effectiveNow) {
                fileVersionMapper.updateFileVersionToNonCurrent(fileId);
            }

            // 保存新版本信息
            FileVersion version = new FileVersion();
            // 使用雪花算法生成唯一版本ID
            version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
            version.setFileId(fileId);

            version.setFileName(newFileName);
            version.setOriginalName(file.getOriginalFilename());
            version.setIsCurrent(effectiveNow ? "1" : "0");
            // 版本级审核状态：管理员为已完成(60)，已归档需求提交的新版本为待审核(10)，其余为已归档(40)
            version.setAuditStatus(adminUpload
                    ? ReqStatusEnum.FINISHED.getCode()
                    : (reqNewVersion
                        ? ReqStatusEnum.PENDING.getCode()
                        : ReqStatusEnum.ARCHIVED.getCode()));
            /* 版本名从原始文件名解析；version_name 非空，解析不到时用「版本N」 */
            String parsedName = fileSupport.parseVersionFromFileName(file.getOriginalFilename());
            version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : ("版本" + newVersionSeq));
            version.setVersionNumber(String.valueOf(newVersionSeq));
            version.setVersionDesc(versionDesc);

            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath + newFileName);
            fileVersionService.insertFileVersion(version);

            // 将标签写入新版本
            if (inheritedTags != null && !inheritedTags.isEmpty()) {
                fileTagHandler.saveVersionTags(version.getVersionId(), fileId, inheritedTags);
            }

            // 更新文件的最新信息
            if (reqNewVersion && !adminUpload) {
                // 不改文件名与物理路径，仅更新时间戳（主表仍指向已归档的当前版本）
                FileManage touch = new FileManage();
                touch.setFileId(fileId);
                touch.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(touch);
            } else {
                // 立即生效的版本：主表同步指向新版本（大小、路径、文件名）
                fileManage.setFileSize(file.getSize());
                fileManage.setFilePath(version.getFilePath());
                if (adminUpload) {
                    fileManage.setFileName(version.getOriginalName());
                    fileManage.setAuditStatus(ReqStatusEnum.FINISHED.getCode());
                }
                fileManage.setUpdateTime(DateUtils.getNowDate());
                fileManageMapper.updateFileManage(fileManage);
            }

            AjaxResult result = fileSupport.buildResult(fileManage, (reqNewVersion && !adminUpload)
                    ? "新版本已提交，等待审核"
                    : "新版本已上传并生效");
            result.put("versionNumber", version.getVersionNumber());
            // 是否仍需审核：管理员上传为 false
            result.put("requireAudit", reqNewVersion && !adminUpload);
            return result;
        } catch (Exception e) {
            // 手动标记事务回滚：异常已在本方法内捕获，不回滚会留下不一致数据
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
            log.error("上传新版本失败：fileId={}", fileId, e);
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 替换已归档需求表的附件。
     * <p>
     * 新增一个版本行而不是就地改旧行：旧版本与旧物理文件全部保留，
     * 任务、派发、需求编号、目录都只认 file_id，因此天然继承。
     * 未关闭的派发记录改绑新版本，否则派发判重（需求 + 组 + 版本）会失效。
     *
     * @param file   上传的文件
     * @param fileId 需求表 ID
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult replaceArchivedFile(MultipartFile file, String fileId) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择要替换的文件");
        }
        // 行锁串行化并发替换，与收口一致
        fileManageMapper.lockRowByFileId(fileId);

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null) {
            return AjaxResult.error("需求表不存在");
        }
        if ("1".equals(fileManage.getIsFolder())) {
            return AjaxResult.error("文件夹不支持替换");
        }
        if ("1".equals(fileManage.getDeleteFlag())) {
            return AjaxResult.error("该需求已作废，不能替换");
        }
        if (!ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus())) {
            return AjaxResult.error("只有已归档的需求表可以替换");
        }
        // 已有待审核新版本时拒绝：两条都要抢「当前版本」会互相覆盖
        if (fileVersionMapper.countPendingVersionByFileId(fileId) > 0) {
            return AjaxResult.error("该需求已有待审核的新版本，请等审核完成后再替换");
        }

        String newFilePath = null;
        try {
            FileVersion oldVersion = fileVersionService.selectCurrentVersionByFileId(fileId);
            String oldVersionNumber = oldVersion == null ? null : oldVersion.getVersionNumber();

            // 物理文件落在原目录，保留旧文件不覆盖
            String oldPath = (oldVersion != null && StringUtils.isNotEmpty(oldVersion.getFilePath()))
                    ? oldVersion.getFilePath() : fileManage.getFilePath();
            if (StringUtils.isEmpty(oldPath)) {
                return AjaxResult.error("原文件路径缺失，无法替换");
            }
            FileInfo fileInfo = FileInfo.fromMultipartFile(file);
            String uploadDirPath = FilenameUtils.getFullPath(oldPath);
            /*
             * 历史数据的 file_path 可能是纯文件名（不含目录），
             * getFullPath 会返回空串，直接上传会落到盘符根目录，
             * 而主表又会被写成 "/xxx"，下载就找不到文件了。
             * 与 uploadFileVersion 一致：回退到默认上传目录。
             */
            if (StringUtils.isEmpty(uploadDirPath)) {
                uploadDirPath = RuoYiConfig.getUploadPath() + DateUtils.datePathByWeek();
            }
            String extSuffix = StringUtils.isEmpty(fileInfo.getExtension()) ? "" : "." + fileInfo.getExtension();

            // 版本号递增：数值 max 与总行数取大者，避免历史非数字版本号撞号
            String maxVersionNumber = fileVersionService.getMaxVersionNumberByFileId(fileId);
            int maxNum = 0;
            if (StringUtils.isNotEmpty(maxVersionNumber)) {
                try {
                    maxNum = Integer.parseInt(maxVersionNumber.trim());
                } catch (NumberFormatException ignored) {
                    maxNum = 0;
                }
            }
            int versionCnt = fileVersionService.countVersionsByFileId(fileId);
            int newSeq = Math.max(maxNum, versionCnt) + 1;
            String versionSeq = String.format("%04d", newSeq);
            String timestamp = TIMESTAMP_FORMAT.format(new Date());
            String newFileName = fileInfo.getBaseName() + "_" + timestamp + "_" + versionSeq + extSuffix;
            FileUploadUtils.upload(uploadDirPath, file, newFileName);

            String dir = uploadDirPath.endsWith("/") || uploadDirPath.endsWith("\\")
                    ? uploadDirPath : uploadDirPath + "/";
            newFilePath = dir + newFileName;

            // 旧版本置非当前：不删行、不删物理文件
            fileVersionMapper.updateFileVersionToNonCurrent(fileId);

            FileVersion version = new FileVersion();
            version.setVersionId(String.valueOf(IdUtil.getSnowflake().nextId()));
            version.setFileId(fileId);
            version.setFileName(newFileName);
            version.setOriginalName(fileInfo.getFullFileName());
            version.setIsCurrent("1");
            /*
             * 状态继承旧版本行，而不是取主表：版本级状态参与多处筛选
             * （待派发要求版本级=40），用旧值保持口径完全不变；
             * 旧版本行缺失时（历史脏数据）才回退到主表。
             */
            version.setAuditStatus(oldVersion != null && StringUtils.isNotEmpty(oldVersion.getAuditStatus())
                    ? oldVersion.getAuditStatus() : fileManage.getAuditStatus());
            String parsedName = fileSupport.parseVersionFromFileName(fileInfo.getFullFileName());
            version.setVersionName(StringUtils.isNotEmpty(parsedName) ? parsedName : ("版本" + newSeq));
            version.setVersionNumber(String.valueOf(newSeq));
            version.setVersionDesc("归档件替换");
            version.setFileSize(file.getSize());
            version.setFilePath(newFilePath);
            fileVersionService.insertFileVersion(version);

            // 标签跟着走：版本级优先，为空时回退文件级
            List<String> tags = oldVersion != null
                    ? fileTagHandler.selectVersionTags(oldVersion.getVersionId())
                    : null;
            if (tags == null || tags.isEmpty()) {
                tags = fileTagHandler.selectFileTags(fileId);
            }
            if (tags != null && !tags.isEmpty()) {
                fileTagHandler.saveVersionTags(version.getVersionId(), fileId, tags);
            }

            // 主表只改路径与大小：文件名、目录、状态、需求编号均不动
            FileManage update = new FileManage();
            update.setFileId(fileId);
            update.setFilePath(newFilePath);
            update.setFileSize(file.getSize());
            update.setFileType(fileInfo.getExtension());
            update.setUpdateBy(SecurityUtils.getUsername());
            update.setUpdateTime(DateUtils.getNowDate());
            fileManageMapper.updateFileManage(update);

            /*
             * 派发记录整体改绑到新版本（含已关闭的）。
             * 派发判重按「需求 + 组 + 版本」且让已关闭记录参与，
             * 只改未关闭的会让关闭保护失效，已终止的组可被重复派发。
             */
            List<String> oldVersionIds = new ArrayList<>();
            List<FileVersion> allVersions = fileVersionService.selectFileVersionByFileId(fileId);
            if (allVersions != null) {
                for (FileVersion v : allVersions) {
                    if (StringUtils.isNotEmpty(v.getVersionId())
                            && !v.getVersionId().equals(version.getVersionId())) {
                        oldVersionIds.add(v.getVersionId());
                    }
                }
            }
            int rebound = fileAssignMapper.rebindAssignVersion(fileId, version.getVersionId(), oldVersionIds);

            String remark = "替换归档件："
                    + (StringUtils.isEmpty(oldVersionNumber) ? "原版本" : ("旧 V" + oldVersionNumber))
                    + " → 新 V" + newSeq + "（" + fileInfo.getFullFileName() + "）";
            FileManage logTarget = fileManageMapper.selectFileManageById(fileId);
            if (logTarget == null) {
                // 理论上不会发生（刚更新过），仅为避开 buildFileOperLog 的空指针
                logTarget = fileManage;
            }
            fileOperLogService.insertFileOperLog(logTarget, "replace_archived",
                    version.getVersionId(), version.getVersionNumber(), remark);

            log.info("替换归档件成功：fileId={} 旧版本={} 新版本={} 改绑派发={}",
                    fileId, oldVersionNumber, newSeq, rebound);
            AjaxResult result = AjaxResult.success("已替换");
            result.put("versionNumber", version.getVersionNumber());
            result.put("reboundAssigns", rebound);
            return result;
        } catch (Exception e) {
            org.springframework.transaction.interceptor.TransactionAspectSupport
                    .currentTransactionStatus().setRollbackOnly();
            /*
             * 事务回滚不会删磁盘上的新文件，这里补一手，
             * 否则替换失败一次就在原目录遗留一个孤儿文件。
             */
            if (newFilePath != null) {
                try {
                    File leftover = new File(newFilePath);
                    if (leftover.exists() && !leftover.delete()) {
                        log.warn("替换归档件失败后未能清理新文件：{}", newFilePath);
                    }
                } catch (Exception ignored) {
                    log.warn("替换归档件失败后清理新文件异常：{}", newFilePath);
                }
            }
            log.error("替换归档件失败：fileId={}", fileId, e);
            return AjaxResult.error("替换失败：" + e.getMessage());
        }
    }
}
