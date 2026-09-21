package com.ruoyi.file.domain.enums;

/**
 * 需求流转动作枚举
 * <p>
 * 每个动作固定了「合法的起始状态」与「目标状态」，状态流转只能经由
 * {@code IFileReqFlowService#changeStatus} 执行，从根上杜绝非法跳转
 * （例如从「待审核」直接跳到「已完成」）。
 * <p>
 * {@code operType} 同时作为写入 {@code sys_file_oper_log} 的操作类型，
 * 前端日志页需同步维护对应的中文标签、图标与颜色。
 *
 * @author ruoyi
 */
public enum ReqActionEnum {

    /** 审核通过：10 待审核 → 30 审核通过 */
    CHECK_PASS("check_pass", "审核通过", ReqStatusEnum.PENDING, ReqStatusEnum.PASSED),

    /** 审核驳回：10 待审核 → 20 已驳回 */
    CHECK_REJECT("check_reject", "审核驳回", ReqStatusEnum.PENDING, ReqStatusEnum.REJECTED),

    /** 驳回后重新提交：20 已驳回 → 10 待审核 */
    RESUBMIT("resubmit", "重新提交", ReqStatusEnum.REJECTED, ReqStatusEnum.PENDING),

    /** 归档入库：30 审核通过 → 40 已归档 */
    ARCHIVE("archive", "归档", ReqStatusEnum.PASSED, ReqStatusEnum.ARCHIVED),

    /** 派发开发：40 已归档 → 50 开发中 */
    ASSIGN("assign", "派发", ReqStatusEnum.ARCHIVED, ReqStatusEnum.DEVELOPING),

    /** 标记完成：50 开发中 → 60 已完成 */
    FINISH("finish", "完成", ReqStatusEnum.DEVELOPING, ReqStatusEnum.FINISHED),

    /**
     * 临时派单返工（T25，2026-09-21）：60 已完成 → 50 开发中。
     * <p>
     * 需求已全部做完、但又要重开某条线时用。**只适用于开发组线**
     * （系统组 / 工业化组）—— 数据组线是自助式的，没有返工机制。
     * <p>
     * 原先 60 是终点，没有任何动作能离开它；返工把主线拉回开发中，
     * 那条返工线做完后由 {@code tryFinish} 再推回 60。
     */
    REWORK("rework", "返工", ReqStatusEnum.FINISHED, ReqStatusEnum.DEVELOPING);

    /** 操作类型（写入 sys_file_oper_log.oper_type） */
    private final String operType;

    /** 动作名称（用于提示文案） */
    private final String label;

    /** 允许的起始状态 */
    private final ReqStatusEnum from;

    /** 目标状态 */
    private final ReqStatusEnum to;

    ReqActionEnum(String operType, String label, ReqStatusEnum from, ReqStatusEnum to) {
        this.operType = operType;
        this.label = label;
        this.from = from;
        this.to = to;
    }

    public String getOperType() {
        return operType;
    }

    public String getLabel() {
        return label;
    }

    public ReqStatusEnum getFrom() {
        return from;
    }

    public ReqStatusEnum getTo() {
        return to;
    }
}
