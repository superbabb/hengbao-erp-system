package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 组合要素（槽位）定义 sys_req_combo_elem
 *
 * @author ruoyi
 */
@Data
public class SysReqComboElem extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 要素ID */
    private String elemId;

    /** 槽位顺序，决定组合键拼接次序 */
    private Integer elemSeq;

    /** 要素名称 */
    private String elemName;

    /** 是否必选：1 是 0 否 */
    private String required;

    /** 状态：0 启用 1 停用 */
    private String status;
}
