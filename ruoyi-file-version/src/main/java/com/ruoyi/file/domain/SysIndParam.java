package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 工业化参数总表 sys_ind_param
 * <p>
 * 只保留 xlsx 的 5 个业务列，五者构成不重复键。
 *
 * @author ruoyi
 */
@Data
public class SysIndParam extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private String paramId;

    /** 芯片型号 */
    private String chipModel;

    /** 数据类型：正式数据 / 测试数据 / 无数据 */
    private String dataType;

    /** 项目需求表名称（旧表名，原文保留） */
    private String reqFileName;

    /** 生产规范名称：对应新版本需求表，历史数据全空 */
    private String specName;

    /** 工业化编号（必填，空编号导入时已剔除） */
    private String industrialCode;

    /** 导入批次 */
    private String importBatch;

    /** 导入告警：编号非十六进制、长度异常等，多条用分号分隔 */
    private String importWarn;

    private String delFlag;
}
