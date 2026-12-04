package com.ruoyi.file.domain;

import java.util.Date;
import java.util.List;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 组合结果 sys_req_combo
 *
 * @author ruoyi
 */
@Data
public class SysReqCombo extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 组合ID */
    private String comboId;

    /** 成员 file_id 按 elem_seq 升序用 $ 拼接 */
    private String comboKey;

    /** 成员需求表名用 $ 拼接，展示用 */
    private String comboLabel;

    /** 成员数 */
    private Integer elemCount;

    /** 工业化编号，由派发人员手填 */
    private String industrialCode;

    /** 状态：0 未派发 1 已派发 2 已完成 */
    private String status;

    /** 派发后对应的组级派发记录 */
    private String assignId;
    private String assignBy;
    private Date assignTime;
    private String groupCode;

    /** 终止标记：1 已终止（0 正常）；与 sys_file_assign.close_flag 同口径 */
    private String closeFlag;
    private String closeBy;
    private String closeByName;
    private Date closeTime;
    private String closeRemark;

    /** 删除标记：0 正常 1 已删 */
    private String delFlag;

    /** 所属批次：一次生成动作产出的组合共享同一批次 */
    private String batchId;

    /** 成员清单，仅查询时填充 */
    private List<SysReqComboItem> items;

    /** 是否可派（仅组合派发页填充）：成员齐全且状态可用 */
    private Boolean dispatchable;

    /** 不可派原因，可派时为空 */
    private String blockedReason;
}
