package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.Date;

/**
 * 「所有派发」页的主行：一张需求表及其派发汇总。
 *
 * @author ruoyi
 */
@Data
public class DispatchOverviewVo
{
    /** 需求表 ID */
    private String fileId;

    /** 需求名称（取最新版本原始名） */
    private String fileName;

    /** 需求编号；旧数据可能为空 */
    private String reqCode;

    /** 项目名称 */
    private String projectName;

    /** 需求表状态（文件级 audit_status） */
    private String auditStatus;

    /** 派发记录总数，含组级与人员级 */
    private Integer assignCount;

    /** 派发数量：组级派发记录数 */
    private Integer groupCount;

    /** 最新派发时间 */
    private Date lastAssignTime;
}
