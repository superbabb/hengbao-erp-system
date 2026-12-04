package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「所有派发」页的展开行：一条组级派发记录。
 *
 * @author ruoyi
 */
@Data
public class DispatchLineVo
{
    /** 派发记录 ID */
    private String assignId;

    /** 需求表 ID */
    private String fileId;

    /** 组编码（data / system / industrial） */
    private String groupCode;

    /** 组中文名 */
    private String groupLabel;

    /** 支线中文名，多条以「、」拼接；该组还没派人时为空 */
    private String lineLabel;

    /** 完成状态：done 已完成 / running 进行中 / closed 已关闭 / idle 待派人 */
    private String doneState;

    /** 是否已关闭（'1' / '0'） */
    private String closeFlag;

    /** 派发时间 */
    private Date assignTime;

    /** 派发者昵称 */
    private String assignByName;

    /** 开发人昵称，取该组下最近一条任务 */
    private String devUserNickName;

    /** 关闭时间 */
    private Date closeTime;

    /** 关闭人昵称 */
    private String closeByName;

    /** 完成时间 */
    private Date finishTime;

    /** 组下人员级派发数（data 组自助线） */
    private Integer staffCount;

    /** 组下人员级派发里未完成的工序数 */
    private Integer staffOpen;

    /** 该组在本需求下的任务数 */
    private Integer taskTotal;

    /** 其中未结单的任务数 */
    private Integer taskOpen;

    /** 该组在本需求下已建的支线编码，逗号拼接 */
    private String taskLines;

    /** 组合ID；仅组合派发行有值 */
    private String comboId;

    /** 组合展示名（主成员名等 N 张）；仅组合派发行有值 */
    private String comboLabel;

    /** 组合内成员表数量 */
    private Integer comboElemCount;

    /** 组合状态：1 已派发、2 已完成；仅组合派发行有值 */
    private String comboStatus;
}
