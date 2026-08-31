package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 文件审核表 sys_file_audit
 * 
 * @author ruoyi
 */
@Data
public class FileAudit extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 审核ID */
    private String auditId;

    /** 文件ID */
    private String fileId;

    /** 版本ID */
    private String versionId;

    /** 文件名 */
    private String fileName;

    /** 项目名称 */
    private String projectName;

    /** 版本号 */
    private String versionNumber;

    /** 申请人ID */
    private Long applyUserId;

    /** 申请人名称 */
    private String applyUserName;

    /** 申请人昵称 */
    private String applyUserNickName;

    /** 审核人ID */
    private Long auditUserId;

    /** 审核人名称 */
    private String auditUserName;

    /** 审核人昵称 */
    private String auditUserNickName;

    /** 审核状态(0:待审核 1:同意 2:拒绝) */
    private String auditStatus;

    /** 申请理由 */
    private String applyReason;

    /** 审核意见 */
    private String auditRemark;
}