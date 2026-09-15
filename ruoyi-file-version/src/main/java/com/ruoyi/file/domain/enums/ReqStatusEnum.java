package com.ruoyi.file.domain.enums;

/**
 * 需求（文件）流转状态枚举
 * <p>
 * 取值与数据字典 {@code req_status} 一一对应。业务代码中禁止直接书写状态字符串，
 * 统一通过本枚举取值与校验，避免出现魔法值。
 *
 * @author ruoyi
 */
public enum ReqStatusEnum {

    /** 已上传，等待审核 */
    PENDING("10", "待审核"),
    /** 审核未通过，等待修改后重新提交 */
    REJECTED("20", "已驳回"),
    /** 审核通过，等待归档入库 */
    PASSED("30", "审核通过"),
    /** 已归档，进入需求库，可下载、可派发 */
    ARCHIVED("40", "已归档"),
    /** 已派发给开发用户，开发中 */
    DEVELOPING("50", "开发中"),
    /** 开发完毕（终态） */
    FINISHED("60", "已完成");

    /** 状态码 */
    private final String code;

    /** 状态名（与字典 dict_label 保持一致） */
    private final String label;

    ReqStatusEnum(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    /**
     * 根据状态码解析枚举
     *
     * @param code 状态码
     * @return 枚举；无法识别时返回 null
     */
    public static ReqStatusEnum of(String code) {
        if (code == null) {
            return null;
        }
        for (ReqStatusEnum status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 状态码 → 中文名（用于提示文案）
     *
     * @param code 状态码
     * @return 中文名；无法识别时返回「未知状态」
     */
    public static String labelOf(String code) {
        ReqStatusEnum status = of(code);
        return status == null ? "未知状态" : status.label;
    }

    /**
     * 是否「已归档及以上」（>&#61; 40）
     * <p>
     * 用于项目下载页等公开公示场景：只展示已归档、开发中、已完成的需求。
     * 文件夹没有状态（audit_status 为 null），调用方需自行豁免。
     *
     * @param code 状态码
     * @return 已归档及以上返回 true；待审核 / 已驳回 / 审核通过或无法识别返回 false
     */
    public static boolean isArchivedOrAbove(String code) {
        ReqStatusEnum status = of(code);
        return status != null && status.ordinal() >= ARCHIVED.ordinal();
    }
}
