package com.ruoyi.file.domain.vo;

import com.ruoyi.file.domain.SysProject;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * 项目候选（派发页面模糊检索用）
 * <p>
 * C-b（2026-10-13）：项目允许重名，派发时命中多个同名项目必须能区分。
 * 区分用的旁证**不额外存字段**，都由现成数据拼出来：
 * 已挂需求表数 + 最近派发时间。
 *
 * @author ruoyi
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysProjectVo extends SysProject
{
    private static final long serialVersionUID = 1L;

    /** 该项目下已挂的需求表数 */
    private Integer fileCount;

    /** 该项目下最近一次派发时间（取需求表的更新时间） */
    private Date lastAssignTime;
}
