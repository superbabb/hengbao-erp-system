package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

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

    /** 绑定的需求表 ID；历史单为空 */
    private String fileId;

    /** 绑定的需求表版本 ID，派发以此为准；历史单为空 */
    private String versionId;

    /** 绑定的需求组合 sys_req_combo.combo_id；按版本挂单时为空 */
    private String comboId;

    /** 只读展示：版本名 / 需求表名，不由前端提交 */
    private String versionName;

    private String fileName;

    /** 所属新旧配对 sys_file_match.match_id；空表示未参与匹配 */
    private String matchId;

    /** 状态：0 正常 / 1 休眠 */
    private String status;

    /** 最后一次休眠操作人 */
    private String sleepBy;

    /** 最后一次休眠时间 */
    private Date sleepTime;

    /** 导入批次 */
    private String importBatch;

    /** 导入告警：编号非十六进制、长度异常等，多条用分号分隔 */
    private String importWarn;

    private String delFlag;

    /** 该单对应的组级派发记录 ID —— 非表字段，未结束工单列表下发给前端做终止用 */
    private String assignId;

    /** 关联任务数 —— 非表字段，未结束工单列表用于区分「已开工」与「新建未派」 */
    private Integer taskCount;

    /** 待建单标记 —— 非表字段，1 表示已派到组但还没有工业化单，只需建单 */
    private Integer pendingBind;

    /** 已派发需求表标记 —— 非表字段，1 表示表级派发行（有单或已有任务） */
    private Integer assignedFile;

    /** 需求编号 —— 非表字段，表级派发行展示用 */
    private String reqCode;

    /** 审核派发人 —— 非表字段，表级派发行展示用 */
    private String assignByName;

    /** 审核派发时间 —— 非表字段，表级派发行展示用 */
    private Date assignTime;

    /** 所属组：表级派发行与未结束单行带出，前端据此跳对应的派发页 */
    private String groupCode;

    /** 该表工业化任务的工序总数 —— 非表字段 */
    private Integer processTotal;

    /** 其中已完成验收的工序数 —— 非表字段 */
    private Integer processDone;

    /** 在途工序（待完成 / 待验收）数 —— 非表字段 */
    private Integer processActive;

    /** 仍未结的工序名（顿号拼接）—— 非表字段，待分派列表展示用 */
    private String pendingProcessNames;
}
