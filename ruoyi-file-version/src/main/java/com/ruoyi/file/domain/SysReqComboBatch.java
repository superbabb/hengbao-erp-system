package com.ruoyi.file.domain;

import java.util.Date;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 组合批次 sys_req_combo_batch
 * <p>
 * 一次「生成组合」动作为一行：笛卡尔积可能产出多个组合，
 * 它们共享同一个 batch_id，组合管理页按批次展示。
 *
 * @author ruoyi
 */
@Data
public class SysReqComboBatch extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 批次ID */
    private String batchId;

    /** 本次各要素的取表快照，一行一个要素：要素名：表a，表b */
    private String elemSnapshot;

    /** 本次实际新建的组合数；全部重复被跳过时为 0 */
    private Integer comboCount;

    /** 备注 */
    private String remark;

    /** 创建人账号 */
    private String createBy;

    /** 创建时间 */
    private Date createTime;
}
