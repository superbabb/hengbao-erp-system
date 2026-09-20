package com.ruoyi.file.domain.vo;

import lombok.Data;

/**
 * 「待上级验收」的一条线（T27，2026-09-20 新增）。
 *
 * <p>开发组派发组长看到的待办：某个子组（系统组 / 工业化组）的某条线，
 * 过程已经被组派发人员全部验收完，等他点验收。
 *
 * <p>为什么不直接用 {@code FileAssign}：那条记录里没有需求名与编号，
 * 页面还要显示「有几个过程」「派给了谁」，这些是 join 或聚合出来的。
 *
 * @author ruoyi
 */
@Data
public class LineVerifyVo
{
    /** 人员级派发记录ID（这条线） */
    private String assignId;

    /** 需求ID */
    private String fileId;

    /** 需求展示名（取最新版本的原始名） */
    private String fileName;

    /** 需求编号（旧数据可能为空） */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /** 支线编码：system / industrial_dev / industrial_test */
    private String lineType;

    /** 组编码：system / industrial */
    private String groupCode;

    /** 开发人员昵称 */
    private String devUserNickName;

    /** 这条线的过程总数 */
    private Integer processCount;
}
