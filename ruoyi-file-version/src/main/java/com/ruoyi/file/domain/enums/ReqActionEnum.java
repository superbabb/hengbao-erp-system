package com.ruoyi.file.domain.enums;

/**
 * 需求流转动作枚举。
 * <p>
 * 每个动作固定合法的起始状态与目标状态，状态流转只能经由
 * {@code IFileReqFlowService#changeStatus} 执行。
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
     * 标记完成（未经组级派发）：40 已归档 → 60 已完成。
     * 组合派发不写组级派发记录、不推进表状态，组合做完时表仍在 40。
     */
    FINISH_FROM_ARCHIVED("finish", "完成", ReqStatusEnum.ARCHIVED, ReqStatusEnum.FINISHED),

    /**
     * 临时派单返工：60 已完成 → 50 开发中，只适用于开发组线。
     */
    REWORK("rework", "返工", ReqStatusEnum.FINISHED, ReqStatusEnum.DEVELOPING),

    /**
     * 关闭派发：50 开发中 → 40 已归档。
     * <p>
     * 派发人员判定这张需求表不需要派到本组时使用。
     * 退回已归档而不是停留 50，是因为「开发中」应当意味着确实有人在干；
     * 全部组都关闭后若无后续安排，需求表应当能被重新派发。
     */
    CLOSE_ASSIGN("close_assign", "关闭派发", ReqStatusEnum.DEVELOPING, ReqStatusEnum.ARCHIVED);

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
