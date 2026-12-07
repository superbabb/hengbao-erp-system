package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileAuditRow;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.domain.FileVersionRow;
import com.hengbao.file.mapper.FileAuditMapper;
import com.hengbao.file.mapper.FileCatalogMapper;
import com.hengbao.file.mapper.FileVersionMapper;
import com.hengbao.file.mapper.WorkflowLookupMapper;
import com.hengbao.file.service.FileOperationLog.Action;
import java.util.Date;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 提交和处理文件及版本的作废申请。
 * @author pigzhu
 */
@Service
public class FileInvalidationService {
    private final FileAuditMapper audits;
    private final FileCatalogMapper files;
    private final FileVersionMapper versions;
    private final WorkflowLookupMapper lookups;
    private final FileOperationLog logs;

    /**
     * 初始化作废申请和日志依赖。
     * @param audits 作废申请 Mapper
     * @param files 文件目录 Mapper
     * @param versions 文件版本 Mapper
     * @param lookups 审核人员查询 Mapper
     * @param logs 文件业务日志服务
     */
    public FileInvalidationService(FileAuditMapper audits, FileCatalogMapper files, FileVersionMapper versions,
                                   WorkflowLookupMapper lookups, FileOperationLog logs) {
        this.audits = audits;
        this.files = files;
        this.versions = versions;
        this.lookups = lookups;
        this.logs = logs;
    }

    /**
     * 保存文件或版本的作废申请。
     * @param fileId 文件 ID
     * @param versionId 可选版本 ID
     * @param reviewerId 指定审核人员 ID
     * @param reason 申请原因
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void apply(String fileId, String versionId, long reviewerId, String reason, CurrentUser user, String ip) {
        var file = lockFile(fileId);
        if ("1".equals(file.getDeleteFlag())) {
            throw new ServiceException("文件已作废");
        }
        FileVersionRow version = StringUtils.hasText(versionId) ? requireVersion(fileId, versionId) : null;
        if (version != null && "1".equals(version.getDeleteFlag())) {
            throw new ServiceException("版本已作废");
        }
        String target = version == null ? null : version.getVersionId();
        if (audits.pending(fileId, target) != 0) {
            throw new ServiceException("已有待审核的作废申请");
        }
        var reviewer = lookups.reviewer(reviewerId);
        if (reviewer == null) {
            throw new ServiceException("请选择有效的审核人员");
        }
        var now = new Date();
        var actor = user.account();
        var audit = new FileAuditRow();
        audit.setAuditId(IdUtil.getSnowflakeNextIdStr());
        audit.setFileId(fileId);
        audit.setVersionId(target);
        audit.setVersionNumber(version == null ? null : version.getVersionNumber());
        audit.setFileName(StringUtils.hasText(file.getFileName()) ? file.getFileName() : file.getCurrentVersionOriginalName());
        audit.setProjectName(file.getProjectName());
        audit.setApplyUserId(actor.getUserId());
        audit.setApplyUserName(actor.getUserName());
        audit.setApplyUserNickName(actor.getNickName());
        audit.setAuditUserId(reviewer.userId());
        audit.setAuditUserName(reviewer.userName());
        audit.setAuditUserNickName(reviewer.nickName());
        audit.setApplyReason(reason);
        audit.setAuditStatus("0");
        audit.setCreateBy(actor.getUserName());
        audit.setCreateTime(now);
        audit.setUpdateBy(actor.getUserName());
        audit.setUpdateTime(now);
        audits.insert(audit);
        logs.record(file, user, ip, new Action("audit_apply", target, audit.getVersionNumber(),
                "提交作废申请：" + reason, null, null));
    }

    /**
     * 按审批结果更新申请，并在通过时作废对应对象。
     * @param auditId 作废申请 ID
     * @param status 审批结果，1 通过，2 驳回
     * @param remark 审批意见
     * @param user 当前认证用户
     * @param ip 请求来源 IP
     */
    @Transactional
    public void review(String auditId, String status, String remark, CurrentUser user, String ip) {
        if (!"1".equals(status) && !"2".equals(status)) {
            throw new ServiceException("审核结果有误");
        }
        var existing = audits.selectById(auditId);
        if (existing == null) {
            throw new ServiceException("作废申请不存在");
        }
        var file = lockFile(existing.getFileId());
        var audit = audits.lock(auditId);
        var actor = user.account();
        if (audit == null || !"0".equals(audit.getAuditStatus())) {
            throw new ServiceException("申请已处理");
        }
        if (!actor.isAdmin() && !actor.getUserId().equals(audit.getAuditUserId())) {
            throw new ServiceException("无权审核此申请");
        }
        boolean pass = "1".equals(status);
        if (pass && StringUtils.hasText(audit.getVersionId())) {
            var version = requireVersion(audit.getFileId(), audit.getVersionId());
            var update = new FileVersionRow();
            update.setVersionId(version.getVersionId());
            update.setDeleteFlag("1");
            update.setUpdateTime(new Date());
            versions.updateById(update);
        } else if (pass) {
            audits.invalidateFile(audit.getFileId());
        }
        audit.setAuditStatus(status);
        audit.setAuditRemark(remark);
        audit.setAuditUserId(actor.getUserId());
        audit.setAuditUserName(actor.getUserName());
        audit.setAuditUserNickName(actor.getNickName());
        audit.setUpdateBy(actor.getUserName());
        audit.setUpdateTime(new Date());
        audits.updateById(audit);
        logs.record(file, user, ip, new Action(pass ? "audit_pass" : "audit_reject", audit.getVersionId(),
                audit.getVersionNumber(), pass ? "作废审核通过" : "作废审核驳回", null, null));
    }

    /**
     * 锁定并读取作废申请涉及的文件。
     * @param fileId 文件 ID
     * @return 文件资料
     */
    private FileRow lockFile(String fileId) {
        if (audits.lockFile(fileId) == null) {
            throw new ServiceException("文件不存在");
        }
        return files.file(fileId);
    }

    /**
     * 校验版本存在并属于指定文件。
     * @param fileId 文件 ID
     * @param versionId 版本 ID
     * @return 文件版本
     */
    private FileVersionRow requireVersion(String fileId, String versionId) {
        var version = versions.selectById(versionId);
        if (version == null || !fileId.equals(version.getFileId())) {
            throw new ServiceException("文件版本不存在");
        }
        return version;
    }
}
