package com.ruoyi.file.domain;

import java.util.Date;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 组合成员 sys_req_combo_item
 *
 * @author ruoyi
 */
@Data
public class SysReqComboItem extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 成员ID */
    private String itemId;

    /** 所属组合 */
    private String comboId;

    /** 槽位顺序 */
    private Integer elemSeq;

    /** 需求表 */
    private String fileId;

    /** 归档时的版本 */
    private String versionId;

    /* 以下为展示字段，不落本表 */

    /** 需求表名 */
    private String fileName;

    /** 需求编号 */
    private String reqCode;

    /** 审核状态 */
    private String auditStatus;
}
