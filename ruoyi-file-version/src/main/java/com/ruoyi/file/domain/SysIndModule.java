package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 工业化模块 sys_ind_module
 * <p>
 * 工业化单下单时选择模块型号的数据来源，替代自由输入。
 *
 * @author ruoyi
 */
@Data
public class SysIndModule extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private String moduleId;

    /** 模块型号，唯一 */
    private String moduleCode;

    /** 显示名 */
    private String moduleName;

    /** 0 启用 / 1 停用 */
    private String status;

    private Integer sortNo;

    private String delFlag;
}
