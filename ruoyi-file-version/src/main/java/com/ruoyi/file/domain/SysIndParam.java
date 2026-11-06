package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 工业化参数总表 sys_ind_param
 *
 * @author ruoyi
 */
@Data
public class SysIndParam extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private String paramId;

    /** 数据来源年份 */
    private String sourceYear;

    private String customerName;

    private String customerProduct;

    /** 芯片型号，三要素之一 */
    private String chipModel;

    /** 数据类型：正式数据 / 测试数据 / 无数据，三要素之一 */
    private String dataType;

    /** 项目需求表名称，三要素之一 */
    private String reqFileName;

    /** 生产规范名称，历史数据全空，后续流程回填 */
    private String specName;

    /** 工业化编号，唯一；空表示待补号 */
    private String industrialCode;

    private String cardType;

    private String pbocType;

    private String jointApp;

    private String projectType;

    private String chipCraft;

    /** 导入批次 */
    private String importBatch;

    /** 导入告警：编号非十六进制、长度异常等，多条用分号分隔 */
    private String importWarn;

    private String delFlag;
}
