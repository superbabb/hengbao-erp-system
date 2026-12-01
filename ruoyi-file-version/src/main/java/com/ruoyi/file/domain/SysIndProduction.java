package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 工业化生产单 sys_ind_production
 * <p>
 * 生产单 = 需求表 + 芯片型号 + 数据类型，三者唯一，一条生产单独立走完整流程。
 * 工业化编号是批次维度，放 {@link SysIndProductionCode}，不进唯一键。
 *
 * @author ruoyi
 */
@Data
public class SysIndProduction extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 待派发 */
    public static final String STATUS_PENDING = "10";
    /** 进行中 */
    public static final String STATUS_RUNNING = "20";
    /** 已休眠 */
    public static final String STATUS_SLEEP = "25";
    /** 已完成 */
    public static final String STATUS_DONE = "40";
    /** 已作废 */
    public static final String STATUS_VOID = "90";

    /** 数据类型：正式数据 */
    public static final String TYPE_FORMAL = "正式数据";
    /** 数据类型：测试数据 */
    public static final String TYPE_TEST = "测试数据";
    /** 数据类型：无数据 */
    public static final String TYPE_NONE = "无数据";

    private String productionId;

    /** 需求表 ID；历史导入未绑定时为空 */
    private String fileId;

    /** 需求表名规范化：去扩展名、折叠空白、小写；未绑定文件时充当需求表身份 */
    private String reqKey;

    /** 芯片型号 / 模块类型 */
    private String chipModel;

    /** 数据类型：正式数据 / 测试数据 / 无数据 */
    private String dataType;

    /** 需求表名快照（原始写法） */
    private String reqFileName;

    /** 生产单号 */
    private String productionNo;

    /** 状态：10 待派发 / 20 进行中 / 25 已休眠 / 40 已完成 / 90 已作废 */
    private String status;

    /** 关联 sys_dev_task，1:1 */
    private Long taskId;

    /** 组包输出后记录的包名 */
    private String packageName;

    /** 休眠原因 */
    private String pauseReason;

    private String pauseBy;

    private java.util.Date pauseTime;

    private String resumeBy;

    private java.util.Date resumeTime;

    private java.util.Date finishTime;

    /** 导入批次；非空表示历史导入 */
    private String importBatch;

    private String delFlag;

    /** 工业化编号 + 生产规范名称，非表字段 */
    private java.util.List<SysIndProductionCode> codes;

    /** 工序清单，非表字段 */
    private java.util.List<com.ruoyi.file.domain.FileDevProcess> processes;
}
