package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 派发记录 sys_file_assign
 * 记录「谁在什么时候把需求派给了谁」
 * @author ruoyi
 */
@Data
public class FileAssign extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 派发ID */
    private String assignId;

    /** 需求ID */
    private String fileId;

    /** 开发用户ID */
    private Long devUserId;

    /** 开发用户账号 */
    private String devUserName;

    /** 开发用户昵称 */
    private String devUserNickName;

    /** 派发人账号 */
    private String assignBy;

    /** 派发人昵称 */
    private String assignByName;

    /** 派发时间 */
    private Date assignTime;

    /** 预计完成时间 */
    private Date expectFinishDate;

    /** 派发说明 */
    private String assignRemark;

    /** 完成时间 */
    private Date finishTime;

    /** 开发完成说明 */
    private String devRemark;

    /** 线路类型：system 系统线/ industrial 工业化 */
    private String lineType;

    /** 派发层级：group 组 / staff 人员 / rework 返工 */
    private String assignLevel;

    /** 上级派发ID：人员级指向组级；返工指向原派发 */
    private String parentAssignId;

    /**
     * 开发组：system / data / industrial。
     * <p>
     * 与 {@link #lineType} 区分：本列存组，支线存 lineType。
     */
    private String groupCode;

    /**
     * 派发针对的版本ID；判重需带上本列。
     */
    private String versionId;

    /**
     * 临时派单批次号；一次临时派单开出的多条线共享它，常规派发为空。
     */
    private String tempAssignId;

    /**
     * 上级验收人账号（二级验收，验收整条线）。
     * <p>
     * 一级验收是组派发人员验收过程，记在 {@code sys_file_dev_process.verify_*}。
     */
    private String upperVerifyBy;

    /** 上级验收人昵称 */
    private String upperVerifyName;

    /** 上级验收时间；非空代表这条线已被上级验收 */
    private Date upperVerifyTime;

    /** 上级验收意见 */
    private String upperVerifyRemark;

    /* ================================================================
       关闭派发（组级记录作废）
       ================================================================ */

    /** 是否已关闭：'1' 已关闭；其它值/null 视为未关闭 */
    private String closeFlag;

    /** 关闭人账号 */
    private String closeBy;

    /** 关闭人昵称 */
    private String closeByName;

    /** 关闭时间 */
    private Date closeTime;

    /** 关闭原因 */
    private String closeRemark;
}
