package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 派发记录 sys_file_assign
 * <p>
 * 承载「两级派发」：
 * <ul>
 *     <li><b>组级</b>（{@code assign_level = 'group'}）—— 审核人员选线路派发到组，
 *         此时 {@code dev_user_id} 为空（尚未指定到人）；</li>
 *     <li><b>人员级</b>（{@code assign_level = 'staff'}）—— 组派发人员指定到开发人，
 *         {@code parent_assign_id} 指向对应的组级记录；</li>
 *     <li><b>返工</b>（{@code assign_level = 'rework'}）—— 临时派单，
 *         {@code parent_assign_id} 指向被返工的原记录。</li>
 * </ul>
 * <p>
 * 说明：「进行中 / 已完成」并非由本表判定 —— 整单完成以
 * {@code sys_file_dev_process} 的过程状态为准。
 * 本表记录的是「谁在什么时候把需求派给了谁」这一事实。
 *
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
}
