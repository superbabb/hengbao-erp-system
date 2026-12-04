package com.ruoyi.file.controller;

import java.util.Arrays;
import java.util.List;
import javax.servlet.http.HttpServletResponse;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileAudit;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.service.IFileAuditService;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.enums.BusinessType;

/**
 * 文件审核Controller
 * 
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/audit")
public class FileAuditController extends BaseController {

    @Autowired
    private IFileAuditService fileAuditService;

    @Autowired
    private IFileManageService fileManageService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    private static final Logger log = LoggerFactory.getLogger(FileAuditController.class);

    /**
     * 新增文件审核申请
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:add')")
    @Log(title = "文件审核", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody FileAudit fileAudit) {
        fileAudit.setApplyUserId(SecurityUtils.getUserId());
        fileAudit.setApplyUserName(SecurityUtils.getUsername());
        fileAudit.setApplyUserNickName(SecurityUtils.getLoginUser().getUser().getNickName());
        fillFileNameIfAbsent(fileAudit);
        int rows = fileAuditService.insertFileAudit(fileAudit);
        if (rows > 0) {
            // 业务日志：记录谁对哪个文件/版本提交了作废申请
            boolean isVersion = fileAudit.getVersionId() != null && !fileAudit.getVersionId().isEmpty();
            String reason = fileAudit.getApplyReason() == null ? "" : fileAudit.getApplyReason();
            writeAuditOperLog(fileAudit, "audit_apply",
                    (isVersion ? "提交版本作废申请" : "提交文件作废申请")
                            + (isVersion && fileAudit.getVersionNumber() != null ? "（版本 " + fileAudit.getVersionNumber() + "）" : "")
                            + (reason.isEmpty() ? "" : "，申请理由：" + reason));
        }
        return toAjax(rows);
    }

    /**
     * 申请单的文件名兜底：前端没传（或传空）时按 fileId 回填。
     * <p>
     * 审计表 file_name 为空的记录在列表里只能靠联查兜底，写时补齐可让新数据自洽。
     * 取值顺序与列表兜底一致：主表文件名 → 最新版本真实文件名。
     */
    private void fillFileNameIfAbsent(FileAudit fileAudit) {
        if (StringUtils.isNotEmpty(fileAudit.getFileName()) || StringUtils.isEmpty(fileAudit.getFileId())) {
            return;
        }
        FileManage fileManage = fileManageService.selectFileManageById(fileAudit.getFileId());
        if (fileManage == null) {
            return;
        }
        fileAudit.setFileName(StringUtils.isNotEmpty(fileManage.getFileName())
                ? fileManage.getFileName() : fileManage.getCurrentVersionOriginalName());
    }

    /**
     * 审核操作
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:audit')")
    @Log(title = "文件审核", businessType = BusinessType.UPDATE)
    @PutMapping("/audit/{auditId}")
    public AjaxResult audit(@PathVariable String auditId, @RequestParam String auditStatus, @RequestParam(required = false) String auditRemark) {
        // 先取申请单：审核会把状态改掉，日志还需要用到文件ID / 版本号等信息
        FileAudit audit = fileAuditService.selectFileAuditById(auditId);
        int result = fileAuditService.auditFile(auditId, auditStatus, auditRemark);
        if (result > 0) {
            boolean pass = "1".equals(auditStatus);
            boolean isVersion = audit != null && audit.getVersionId() != null && !audit.getVersionId().isEmpty();
            String remark = (pass ? "作废审核通过，已作废" : "作废审核驳回")
                    + (isVersion ? "版本" : "文件")
                    + (auditRemark == null || auditRemark.isEmpty() ? "" : "，审核意见：" + auditRemark);
            writeAuditOperLog(audit, pass ? "audit_pass" : "audit_reject", remark);
            if (pass) {
                return AjaxResult.success("审核通过，文件已作废");
            } else {
                return AjaxResult.success("审核不通过");
            }
        }
        return AjaxResult.error("审核失败，该申请可能已被处理");
    }

    /**
     * 写文件作废审核的业务操作日志（sys_file_oper_log）。
     * 日志属于辅助留痕，失败不应影响审核主流程，因此这里吞掉异常，仅记录错误日志。
     *
     * @param audit    审核申请单（需含 fileId / versionId / versionNumber）
     * @param operType 操作类型：audit_apply / audit_pass / audit_reject
     * @param remark   日志描述
     */
    private void writeAuditOperLog(FileAudit audit, String operType, String remark) {
        if (audit == null || audit.getFileId() == null) {
            return;
        }
        try {
            FileManage fileManage = fileManageService.selectFileManageById(audit.getFileId());
            if (fileManage == null) {
                return;
            }
            fileOperLogService.insertFileOperLog(fileManage, operType, audit.getVersionId(),
                    audit.getVersionNumber(), remark);
        } catch (Exception e) {
            log.error("写作废审核业务日志失败：auditId={}, operType={}", audit.getAuditId(), operType, e);
        }
    }

    /**
     * 查询文件审核列表
     */
    /**
     * 审核记录的排序列。该接口同时服务「审核记录」页与「作废审核」页签，
     * 两边表头不同，白名单取并集。
     */
    private static final List<String> SORT_COLUMNS = Arrays.asList(
            "a.create_time", "a.update_time", "a.project_name", "a.version_number",
            "a.apply_user_nick_name", "a.apply_reason", "a.audit_status", "a.audit_remark");

    @PreAuthorize("@ss.hasPermi('system:file:audit:list')")
    @GetMapping("/list")
    public TableDataInfo list(FileAudit fileAudit) {
        startPage(SORT_COLUMNS);
        List<FileAudit> list = fileAuditService.selectFileAuditList(fileAudit);
        return getDataTable(list);
    }

    /**
     * 获取文件审核详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:query')")
    @GetMapping(value = "/{auditId}")
    public AjaxResult getInfo(@PathVariable("auditId") String auditId) {
        return AjaxResult.success(fileAuditService.selectFileAuditById(auditId));
    }

    /**
     * 根据文件ID查询审核记录
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:query')")
    @GetMapping("/file/{fileId}")
    public AjaxResult getAuditByFileId(@PathVariable String fileId) {
        return AjaxResult.success(fileAuditService.selectFileAuditByFileId(fileId));
    }

    /**
     * 获取审核人员列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:list')")
    @GetMapping("/users")
    public AjaxResult getAuditUsers() {
        return AjaxResult.success(fileAuditService.getAuditUsers());
    }


}