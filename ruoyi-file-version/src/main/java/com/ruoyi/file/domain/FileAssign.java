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

    /** 开发用户ID（人员级派发时才有值；组级派发为空） */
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

    /** 完成时间（历史字段，T1 建表时保留） */
    private Date finishTime;

    /** 开发完成说明（历史字段） */
    private String devRemark;

    /** 线路类型：system 系统线 / industrial 工业化线 */
    private String lineType;

    /** 派发层级：group 组级 / staff 人员级 / rework 返工 */
    private String assignLevel;

    /** 上级派发ID：人员级指向组级；返工指向原派发 */
    private String parentAssignId;

    /**
     * 开发组：system / data / industrial。
     * <p>
     * 2026-09-19 新增。审核按「组」派发（组级记录写本列），
     * 而 {@link #lineType} 保持只存支线 —— 两者含义不同，不能挤在一列。
     * 工业化组一条组级记录可能对应两条支线，这也是一列装不下的。
     */
    private String groupCode;

    /**
     * 派发针对的**版本**。
     * <p>
     * 2026-09-19 新增。需求按版本跟踪：同一需求的 V1 派过之后，
     * V2 再派时若只按 file_id 判重，会被 V1 的记录误判成「已派」。
     * 判重必须带上本列。
     */
    private String versionId;

    /**
     * 临时派单批次号。
     * <p>
     * 2026-09-19 新增。补开支线时若当前线已结束，要走临时派单；
     * 一次临时派单可能开多条线，这几条记录共享同一个批次号，
     * 便于归组与追溯。**常规派发该列为空**。
     */
    private String tempAssignId;

    /**
     * 上级验收人账号（T27，2026-09-20 新增）。
     * <p>
     * 验收是**两级**的：
     * <ul>
     *     <li>一级 —— 组派发人员验收**过程**，记在
     *         {@code sys_file_dev_process.verify_*}；</li>
     *     <li>二级 —— 开发组派发组长验收**整条线**，就是本组字段。</li>
     * </ul>
     * 只有子组（系统组 / 工业化组）的线需要二级验收；
     * 数据组是顶层组、没有上级，过程全部验收完即这条线完成。
     */
    private String upperVerifyBy;

    /** 上级验收人昵称 */
    private String upperVerifyName;

    /**
     * 上级验收时间。
     * <p>
     * <b>非空代表这条线已被上级验收</b> —— 「整单完成」（50 → 60）
     * 要靠它判定，所以不要用其他字段代替。
     */
    private Date upperVerifyTime;

    /** 上级验收意见 */
    private String upperVerifyRemark;
}
