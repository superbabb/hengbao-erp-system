package com.ruoyi.file.domain;

import lombok.Data;

/**
 * 生产单的工业化编号 / 生产规范名称 sys_ind_production_code
 * <p>
 * 一个生产单可以挂多个，历史数据里同一三要素组合有 1~4 个以上批次编号。
 *
 * @author ruoyi
 */
@Data
public class SysIndProductionCode
{
    private String id;

    private String productionId;

    /** 工业化编号 */
    private String industrialCode;

    /** 生产规范名称 */
    private String specName;

    /** 来源：history / manual */
    private String source;

    private String createBy;

    private java.util.Date createTime;
}
