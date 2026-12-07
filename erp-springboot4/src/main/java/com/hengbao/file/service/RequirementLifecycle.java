package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.domain.RequirementFileName;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.mapper.RequirementCheckMapper;
import com.hengbao.file.mapper.RequirementCheckMapper.Check;
import com.hengbao.file.service.FileOperationLog.Action;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 处理需求提交、修改、上传审核和归档流转。
 * @author pigzhu
 */
@Service
public class RequirementLifecycle {
    private static final String PENDING = "10";
    private static final String REJECTED = "20";
    private static final String APPROVED = "30";
    private static final String ARCHIVED = "40";
    private static final Set<String> RELEASED = Set.of(ARCHIVED, "50", "60");

    private final FileEntryMapper entries;
    private final FileVersionMapper versions;
    private final RequirementCheckMapper checks;
    private final FileEntryChanges changes;
    private final RequirementAttachments attachments;
    private final FileCatalog catalog;
    private final FileOperationLog logs;
    private final ApplicationEventPublisher events;

    /**
     * 初始化需求流转依赖。
     * @param entries 文件主表 Mapper
     * @param versions 文件版本 Mapper
     * @param checks 上传审核记录 Mapper
     * @param changes 文件目录与标签操作
     * @param attachments 附件存储服务
     * @param catalog 文件名查重服务
     * @param logs 文件业务日志
     * @param events 需求提交通知事件发布器
     */
    public RequirementLifecycle(FileEntryMapper entries, FileVersionMapper versions, RequirementCheckMapper checks,
                                FileEntryChanges changes, RequirementAttachments attachments, FileCatalog catalog,
                                FileOperationLog logs, ApplicationEventPublisher events) {
        this.entries = entries;
        this.versions = versions;
        this.checks = checks;
        this.changes = changes;
        this.attachments = attachments;
        this.catalog = catalog;
        this.logs = logs;
        this.events = events;
    }

    /**
     * 上传新需求，建立待审核主记录和初始版本。
     * @param upload 上传附件
     * @param name 前端填写的展示文件名
     * @param remark 需求备注
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 新需求记录
     */
    @Transactional
    public FileRow submit(MultipartFile upload, String name, String remark, CurrentUser user, String ip) {
        if (upload == null || upload.isEmpty()) {
            throw new ServiceException("请选择要上传的文件");
        }
        String display = displayName(name, RequirementAttachments.extension(upload.getOriginalFilename()));
        checkDuplicate(display, null);
        var file = persistUpload(upload, display, remark, changes.directory("/"), null, List.of(), PENDING, user, ip);
        events.publishEvent(new Submitted(file.getFileId(), display, user.account().getNickName()));
        return file;
    }

    /**
     * 保存文件、初始版本及提交日志。
     * @param upload 上传附件
     * @param display 文件展示名
     * @param remark 文件备注
     * @param parent 上传目录
     * @param projectName 可选的项目名称
     * @param tags 文件标签
     * @param status 初始审核状态
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 新文件记录
     */
    FileRow persistUpload(MultipartFile upload, String display, String remark, FileRow parent,
                          String projectName, List<String> tags, String status, CurrentUser user, String ip) {
        var saved = attachments.store(upload);
        var file = new FileRow();
        String id = IdUtil.getSnowflakeNextIdStr();
        var now = new Date();
        file.setFileId(id);
        file.setParentId(parent.getFileId());
        file.setCurrentPath(parent.getCurrentPath());
        file.setProjectId(parent.getProjectId());
        file.setProjectName(StringUtils.hasText(parent.getProjectName()) ? parent.getProjectName() : projectName);
        file.setIsFolder("0");
        file.setDeleteFlag("0");
        file.setAuditStatus(status);
        file.setFileName(display);
        file.setFilePath(saved.path().toString());
        file.setFileType(saved.extension());
        file.setFileSize(saved.size());
        file.setRemark(remark);
        file.setCreateBy(user.account().getUserName());
        file.setCreateTime(now);
        file.setUpdateBy(user.account().getUserName());
        file.setUpdateTime(now);
        entries.insert(file);
        var version = new FileVersionRow();
        version.setVersionId(id);
        version.setFileId(id);
        version.setVersionNumber("1");
        version.setVersionName(Objects.toString(RequirementFileName.parse(display).versionDisplay(), "版本1"));
        version.setIsCurrent("1");
        version.setAuditStatus(status);
        version.setDeleteFlag("0");
        version.setDownloadCount(0L);
        version.setCreateTime(now);
        version.setCreateBy(user.account().getUserName());
        setAttachment(version, saved, display);
        versions.insert(version);
        changes.replaceTags(id, null, tags, user);
        file.setTags(tags);
        logs.record(file, user, ip, new Action("upload", id, "1", remark, null, status));
        return file;
    }

    /**
     * 修改待审核需求，或为已驳回需求更换附件后重新提交。
     * @param fileId 需求 ID
     * @param upload 可选的新附件
     * @param tags 可选的逗号分隔标签
     * @param remark 提交备注
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void edit(String fileId, MultipartFile upload, String tags, String remark, CurrentUser user, String ip) {
        FileRow file = changes.lockRequirement(fileId);
        String before = file.getAuditStatus();
        boolean rejected = REJECTED.equals(before);
        if (!PENDING.equals(before) && !rejected) {
            throw new ServiceException("当前需求不可修改");
        }
        if (!canEdit(file, user)) {
            throw new ServiceException("无权修改该需求");
        }
        boolean hasFile = upload != null && !upload.isEmpty();
        if (rejected && !hasFile) {
            throw new ServiceException("重新提交前请上传附件");
        }
        String name = hasFile ? displayName(upload.getOriginalFilename(), "") : file.getFileName();
        checkDuplicate(name, fileId);
        var current = versions.current(fileId);
        if (hasFile) {
            if (current == null) {
                throw new ServiceException("需求没有可用版本");
            }
            var saved = attachments.store(upload);
            String previous = StringUtils.hasText(current.getFilePath()) ? current.getFilePath() : file.getFilePath();
            setAttachment(current, saved, name);
            current.setVersionName(Objects.toString(RequirementFileName.parse(name).versionDisplay(),
                    "版本" + current.getVersionNumber()));
            current.setAuditStatus(PENDING);
            current.setUpdateBy(user.account().getUserName());
            current.setUpdateTime(new Date());
            versions.updateById(current);
            file.setFileName(name);
            file.setFilePath(current.getFilePath());
            file.setFileSize(current.getFileSize());
            file.setFileType(saved.extension());
            attachments.removeAfterCommit(previous);
        }
        if (tags != null) {
            List<String> values = Arrays.stream(tags.split(",")).map(String::trim).filter(StringUtils::hasText).distinct().toList();
            changes.replaceTags(fileId, null, values, user);
            file.setTags(values);
        }
        if (remark != null) {
            file.setRemark(remark);
        }
        file.setAuditStatus(PENDING);
        changes.update(file, user);
        logs.record(file, user, ip, new Action(rejected ? "resubmit" : "edit_req",
                current == null ? null : current.getVersionId(), current == null ? null : current.getVersionNumber(),
                remark, before, PENDING));
        if (rejected) {
            events.publishEvent(new Submitted(fileId, file.getFileName(), user.account().getNickName()));
        }
    }

    /**
     * 审核需求或新版本，通过时按传入选项同事务归档。
     * @param command 审核和可选归档数据
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 归档后的需求号，单独审核时为 null
     */
    @Transactional
    public String review(Review command, CurrentUser user, String ip) {
        boolean pass = "1".equals(command.checkResult());
        if (!pass && !"2".equals(command.checkResult())) {
            throw new ServiceException("审核结果有误");
        }
        boolean archive = pass && (StringUtils.hasText(command.targetPath()) || StringUtils.hasText(command.mergeIntoFileId()));
        String mergeId = archive && StringUtils.hasText(command.mergeIntoFileId()) ? command.mergeIntoFileId() : null;
        FileRow file = lockForArchive(command.fileId(), mergeId);
        String before = file.getAuditStatus();
        boolean versionOnly = released(before);
        var pending = versions.byStatus(file.getFileId(), PENDING);
        if (versionOnly ? pending.isEmpty() : !PENDING.equals(before)) {
            throw new ServiceException("需求没有待审核内容");
        }
        String next = pass ? APPROVED : REJECTED;
        List<FileVersionRow> selected = versionOnly ? List.of(pending.getFirst()) : pending;
        for (FileVersionRow version : selected) {
            updateVersionState(version, next, user);
            if (!pass) {
                attachments.removeAfterCommit(version.getFilePath());
            }
        }
        if (!versionOnly) {
            file.setAuditStatus(next);
            changes.update(file, user);
        }
        var reviewed = selected.isEmpty() ? null : selected.getFirst();
        String versionId = versionOnly ? reviewed.getVersionId() : null;
        String versionNumber = reviewed == null ? null : reviewed.getVersionNumber();
        var actor = user.account();
        checks.insert(new Check(IdUtil.getSnowflakeNextIdStr(), file.getFileId(), versionId, PENDING, next,
                command.checkResult(), command.remark(), actor.getUserName(), actor.getNickName(), null));
        logs.record(file, user, ip, new Action(pass ? "check_pass" : "check_reject", versionId, versionNumber,
                command.remark(), PENDING, next));
        if (!archive) {
            return null;
        }
        return archiveLocked(file, new Archive(file.getFileId(), command.targetPath(), mergeId,
                "审核通过后自动归档", command.markNewFile()), user, ip);
    }

    /**
     * 归档已审核通过的需求或版本。
     * @param command 目标目录或并入目标
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 归档需求号
     */
    @Transactional
    public String archive(Archive command, CurrentUser user, String ip) {
        return archiveLocked(lockForArchive(command.fileId(), command.mergeIntoFileId()), command, user, ip);
    }

    /**
     * 按固定顺序锁定归档来源及可选的并入目标。
     * @param fileId 来源需求 ID
     * @param targetId 可选的并入目标 ID
     * @return 来源需求
     */
    private FileRow lockForArchive(String fileId, String targetId) {
        if (!StringUtils.hasText(targetId)) {
            return changes.lockRequirement(fileId);
        }
        if (fileId.equals(targetId)) {
            throw new ServiceException("不能并入自身");
        }
        boolean sourceFirst = fileId.compareTo(targetId) < 0;
        var first = changes.lockRequirement(sourceFirst ? fileId : targetId);
        var second = changes.lockRequirement(sourceFirst ? targetId : fileId);
        return sourceFirst ? first : second;
    }

    /**
     * 在文件锁定后确定归档形式并更新需求及其版本。
     * @param file 待归档需求
     * @param command 归档选项
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 归档需求号
     */
    private String archiveLocked(FileRow file, Archive command, CurrentUser user, String ip) {
        boolean versionOnly = released(file.getAuditStatus());
        if (!versionOnly && !APPROVED.equals(file.getAuditStatus())) {
            throw new ServiceException("需求尚未审核通过");
        }
        var approved = versions.byStatus(file.getFileId(), APPROVED);
        if (approved.isEmpty()) {
            throw new ServiceException("没有可归档的版本");
        }
        if (StringUtils.hasText(command.mergeIntoFileId())) {
            return merge(file, approved.getFirst(), command, user, ip);
        }
        if (!versionOnly) {
            if (!StringUtils.hasText(command.targetPath())) {
                throw new ServiceException("请选择存放目录");
            }
            var folder = changes.directory(command.targetPath());
            if ("root".equals(folder.getFileId())) {
                throw new ServiceException("请选择已有业务目录");
            }
            if (entries.countName(folder.getFileId(), file.getFileName(), file.getFileId()) != 0) {
                throw new ServiceException("目标目录已有同名文件");
            }
            file.setParentId(folder.getFileId());
            file.setCurrentPath(folder.getCurrentPath());
            file.setProjectName(folder.getProjectName());
            file.setReqCode(nextCode());
            var inherited = versions.tags(folder.getFileId()).stream().filter(tag -> tag.versionId() == null)
                    .map(FileVersionMapper.VersionTag::dictValue).toList();
            if (!inherited.isEmpty()) {
                changes.replaceTags(file.getFileId(), null, inherited, user);
                file.setTags(inherited);
            }
        }
        var version = approved.getFirst();
        var transitions = versionOnly ? List.of(version) : approved;
        transitions.forEach(item -> updateVersionState(item, ARCHIVED, user));
        pointToVersion(file, version, user);
        if (!versionOnly && Boolean.TRUE.equals(command.markNewFile()) && isExcel(file.getFileType())) {
            entries.markNew(IdUtil.getSnowflakeNextIdStr(), file.getFileId(), file.getParentId(),
                    user.account().getUserName());
        }
        logs.record(file, user, ip, new Action("archive", version.getVersionId(), version.getVersionNumber(),
                command.remark(), APPROVED, ARCHIVED));
        return file.getReqCode();
    }

    /**
     * 将通过审核的源版本并入已有归档需求。
     * @param source 来源需求
     * @param version 来源版本
     * @param command 并入选项
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     * @return 既有需求编号
     */
    private String merge(FileRow source, FileVersionRow version, Archive command, CurrentUser user, String ip) {
        if (released(source.getAuditStatus())) {
            throw new ServiceException("已归档需求不能并入其他需求");
        }
        FileRow target = changes.lockRequirement(command.mergeIntoFileId());
        if (StringUtils.hasText(target.getAuditStatus()) && !released(target.getAuditStatus())) {
            throw new ServiceException("目标需求尚未归档");
        }
        if (versions.duplicateName(target.getFileId(), version.getOriginalName()) != 0) {
            throw new ServiceException("目标需求已有同名版本");
        }
        String oldNumber = version.getVersionNumber();
        version.setFileId(target.getFileId());
        version.setVersionNumber(Integer.toString(versions.nextNumber(target.getFileId())));
        updateVersionState(version, ARCHIVED, user);
        entries.rebindVersionTags(version.getVersionId(), target.getFileId());
        pointToVersion(target, version, user);
        source.setDeleteFlag("1");
        source.setRemark("已并入需求 " + Objects.toString(target.getReqCode(), ""));
        changes.update(source, user);
        logs.record(source, user, ip, new Action("merge_out", version.getVersionId(), oldNumber, source.getRemark(), null, null));
        logs.record(target, user, ip, new Action("archive", version.getVersionId(), version.getVersionNumber(),
                command.remark(), APPROVED, ARCHIVED));
        return target.getReqCode();
    }

    /**
     * 设置当前版本并同步需求主表的附件信息。
     * @param file 归档需求
     * @param version 生效的版本
     * @param user 当前认证用户
     */
    private void pointToVersion(FileRow file, FileVersionRow version, CurrentUser user) {
        versions.setCurrent(file.getFileId(), version.getVersionId());
        file.setFileName(version.getOriginalName());
        file.setFilePath(version.getFilePath());
        file.setFileSize(version.getFileSize());
        file.setFileType(RequirementAttachments.extension(version.getFilePath()));
        file.setAuditStatus(ARCHIVED);
        changes.update(file, user);
    }

    /**
     * 更新文件版本审核状态。
     * @param version 待更新版本
     * @param status 新状态
     * @param user 当前认证用户
     */
    private void updateVersionState(FileVersionRow version, String status, CurrentUser user) {
        version.setAuditStatus(status);
        version.setUpdateBy(user.account().getUserName());
        version.setUpdateTime(new Date());
        versions.updateById(version);
    }

    /**
     * 登记同一归档日内的下一个需求编号。
     * @return 日期前缀和补零后的流水号
     */
    private String nextCode() {
        String prefix = "REQ-" + LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
        return prefix + String.format(Locale.ROOT, "%04d", Math.addExact(entries.maxRequestSequence(prefix), 1));
    }

    /**
     * 判断账号可以修改指定需求。
     * @param file 需求文件
     * @param user 当前认证用户
     * @return 可修改时为 true
     */
    private boolean canEdit(FileRow file, CurrentUser user) {
        return user.account().isAdmin()
                || user.roles().stream().anyMatch(role -> PatternMatchUtils.simpleMatch(role, "tech"))
                || (user.account().getUserName().equals(file.getCreateBy())
                    && user.roles().stream().anyMatch(role -> PatternMatchUtils.simpleMatch(role, "bussiness")));
    }

    /**
     * 阻止提交同系列且未被驳回的相同版本。
     * @param name 展示文件名
     * @param exceptId 修改时排除的文件 ID
     */
    void checkDuplicate(String name, String exceptId) {
        if (catalog.duplicate(name, exceptId).isPresent()) {
            throw new ServiceException("该需求版本已存在");
        }
    }

    /**
     * 设置版本记录的显示名和物理文件数据。
     * @param version 文件版本
     * @param saved 已保存的附件
     * @param display 展示文件名
     */
    static void setAttachment(FileVersionRow version, RequirementAttachments.Stored saved, String display) {
        version.setOriginalName(display);
        version.setFileName(saved.path().getFileName().toString());
        version.setFilePath(saved.path().toString());
        version.setFileSize(saved.size());
    }

    /**
     * 清理上传展示文件名，并在缺少扩展名时补全。
     * @param rawName 展示文件名或浏览器提交的原始名称
     * @param extension 物理文件扩展名
     * @return 可展示的文件名
     */
    static String displayName(String rawName, String extension) {
        String name = Objects.toString(rawName, "").trim().replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[/:*?\"<>|\\p{Cntrl}]", "").trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            throw new ServiceException("文件名有误");
        }
        if (name.length() > 200) {
            name = name.substring(0, 200);
        }
        return name.lastIndexOf('.') <= 0 && !extension.isEmpty() ? name + "." + extension : name;
    }

    /**
     * 判断需求状态属于已归档及后续阶段。
     * @param status 需求审核状态
     * @return 已归档、开发中或已完成时为 true
     */
    static boolean released(String status) {
        return status != null && RELEASED.contains(status);
    }

    /**
     * 判断需求附件为 Excel 文件。
     * @param extension 扩展名
     * @return xls 或 xlsx 时为 true
     */
    private boolean isExcel(String extension) {
        return "xls".equalsIgnoreCase(extension) || "xlsx".equalsIgnoreCase(extension);
    }

    /**
     * 上传审核和通过后自动归档的数据。
     * @author pigzhu
     */
    public record Review(String fileId, String checkResult, String remark, String targetPath,
                         String mergeIntoFileId, Boolean markNewFile) {}

    /**
     * 归档目录、并入目标及标记选项。
     * @author pigzhu
     */
    public record Archive(String fileId, String targetPath, String mergeIntoFileId, String remark, Boolean markNewFile) {}

    /**
     * 需求提交后用于提醒审核人员的事件。
     * @author pigzhu
     */
    public record Submitted(String fileId, String fileName, String submitterName) {}
}
