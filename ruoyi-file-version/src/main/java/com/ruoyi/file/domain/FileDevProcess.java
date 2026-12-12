package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 开发过程记录 sys_file_dev_process
 * <p>
 * 每条线路的每个过程一行，串行执行。<b>两级完成制</b>：
 * <pre>
 *   开发人员点「完成」 → status = 1 待验收
 *          ↓
 *   派发人员验收通过   → status = 2 已完成
 * </pre>
 * 整单完成判定：该需求**所有已派发线路**的过程全部为 {@code 2} 时，
 * 主线才由 50 开发中 → 60 已完成。
 *
 * @author ruoyi
 */
@Data
public class FileDevProcess extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 过程ID */
    private String processId;

    /** 需求ID */
    private String fileId;

    /** 关联的派发记录ID（人员级派发） */
    private String assignId;

    /**
     * 所属任务Id
     * 可空 。
     */
    private Long taskId;

    /** 线路类型：system / industrial */
    private String lineType;

    /** 过程编码，如 sys_dev / ind_checklist */
    private String processCode;

    /** 过程名（冗余，便于展示） */
    private String processName;

    /** 串行序号，从 1 开始 */
    private Integer seqNo;

    /** 是否必须上传附件才能提交验收：1 是 / 0 否 */
    private String needAttach;

    /** 状态：0 未开始 / 1 待验收 / 2 已完成 */
    private String status;

    /** 附件物理路径 */
    private String attachPath;

    /** 附件原始名 */
    private String attachName;

    /** 开发人员ID */
    private Long devUserId;

    /** 开发人员账号 */
    private String devUserName;

    /**
     * 开发人员昵称。
     * <p>
     * 不是 {@code sys_file_dev_process} 的列，由查询 join {@code sys_user} 得到，
     * 仅供界面展示「昵称（账号）」。
     */
    private String devUserNickName;

    /** 开发人员点「完成」的时间 */
    private Date devFinishTime;

    /** 开发说明 */
    private String devRemark;

    /** 验收人账号（派发人员） */
    private String verifyBy;

    /** 验收人昵称 */
    private String verifyName;

    /** 验收时间 */
    private Date verifyTime;

    /** 验收意见（不通过时写原因） */
    private String verifyRemark;

    /** 组包名：组工业化包提交时填写 */
    private String packageName;

    /** 开发提交的 SVN 地址，一行一条 */
    private String svnUrl;

    /** 所属工业化单；只有组包及其后工序带值 */
    private String paramId;
}
