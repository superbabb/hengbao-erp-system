package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 需求审核记录对象 sys_file_check，一轮审核一行，不覆盖旧记录。
 *
 * @author ruoyi
 */
@Data
public class SysFileCheck extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 审核记录ID */
    private String checkId;

    /** 文件ID */
    private String fileId;

    /** 版本ID（可选，审核针对某个版本时记录） */
    private String versionId;

    /** 审核前状态（字典 req_status） */
    private String beforeStatus;

    /** 审核后状态（字典 req_status） */
    private String afterStatus;

    /** 审核结果：1 通过 / 2 驳回 */
    private String checkResult;

    /** 审核意见 */
    private String checkRemark;

    /** 审核人登录名 */
    private String checkBy;

    /** 审核人昵称（冗余存储） */
    private String checkByName;

    /** 审核时间 */
    private Date checkTime;
}
