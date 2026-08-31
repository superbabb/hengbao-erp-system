package com.ruoyi.file.controller;

import java.util.List;
import javax.servlet.http.HttpServletResponse;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.domain.FileAudit;
import com.ruoyi.file.service.IFileAuditService;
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
        return toAjax(fileAuditService.insertFileAudit(fileAudit));
    }

    /**
     * 审核操作
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:audit')")
    @Log(title = "文件审核", businessType = BusinessType.UPDATE)
    @PutMapping("/audit/{auditId}")
    public AjaxResult audit(@PathVariable String auditId, @RequestParam String auditStatus, @RequestParam(required = false) String auditRemark) {
        int result = fileAuditService.auditFile(auditId, auditStatus, auditRemark);
        if (result > 0) {
            if ("1".equals(auditStatus)) {
                return AjaxResult.success("审核通过，文件已作废");
            } else {
                return AjaxResult.success("审核不通过");
            }
        }
        return AjaxResult.error("审核失败，该申请可能已被处理");
    }

    /**
     * 查询文件审核列表
     */
    @PreAuthorize("@ss.hasPermi('system:file:audit:list')")
    @GetMapping("/list")
    public TableDataInfo list(FileAudit fileAudit) {
        startPage();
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