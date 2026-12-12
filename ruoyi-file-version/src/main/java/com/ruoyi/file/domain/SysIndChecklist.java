package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 工业化检查表 sys_ind_checklist
 * <p>
 * 旧系统 XT_SCM_CHECKLISTMANAGEMENT 导入，挂在工业化单下。
 *
 * @author ruoyi
 */
@Data
public class SysIndChecklist extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private String checklistId;

    /** 检查表编号，旧系统 CKCODE，唯一 */
    private String checkCode;

    /** 旧系统单号原值，可能为空或「作废」 */
    private String sourceProductId;

    /** 规范化单号，可直接匹配 sys_ind_param.industrial_code */
    private String industrialCode;

    /** 关联的工业化单；历史数据未关联时为空 */
    private String paramId;

    /** 检查表名称 */
    private String checkName;

    /** 需求表名称 */
    private String reqFileName;

    /** 芯片型号 */
    private String chipModel;

    /** 数据类型 */
    private String dataType;

    /** 来源：legacy 旧系统导入 / legacy-orphan 旧系统孤儿文件占位 */
    private String source;

    private String delFlag;

    /** 检查表内的 SVN 文件条目数 —— 非表字段 */
    private Integer fileCount;
}
