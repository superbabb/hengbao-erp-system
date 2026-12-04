package com.ruoyi.file.domain;

import java.util.Date;

import lombok.Data;

/**
 * 工业化参数变更日志 sys_ind_param_log
 *
 * @author ruoyi
 */
@Data
public class SysIndParamLog
{
    private String logId;

    private String paramId;

    /** 冗余编号，便于按编号查历史 */
    private String industrialCode;

    /** import / edit / manual */
    private String changeType;

    /** 改的哪一列，edit 时填 */
    private String fieldName;

    private String oldValue;

    private String newValue;

    private String batchNo;

    private String operBy;

    private Date operTime;
}
