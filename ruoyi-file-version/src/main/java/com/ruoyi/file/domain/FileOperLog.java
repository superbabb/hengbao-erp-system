package com.ruoyi.file.domain;

import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;

/**
 * 文件操作记录对象 sys_file_oper_log
 * 
 * @author ruoyi
 */
@Data
public class FileOperLog extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 操作ID */
    private String operId;

    /** 文件ID */
    @Excel(name = "文件ID")
    private String fileId;

    /** 版本ID */
    @Excel(name = "版本ID")
    private String versionId;

    /** 项目名称 */
    @Excel(name = "项目名称")
    private String projectName;

    /** 业务类型 */
    @Excel(name = "业务类型")
    private String businessType;
    private String businessTypeName;

    /** 文件名称 */
    @Excel(name = "文件名称")
    private String fileName;

    /** 版本号 */
    @Excel(name = "版本号")
    private String versionNumber;

    /** 文件大小(字节) */
    @Excel(name = "文件大小")
    private Long fileSize;

    /** 操作类型(upload/download) */
    @Excel(name = "操作类型")
    private String operType;

    /** 操作用户ID */
    @Excel(name = "操作用户ID")
    private Long operUserId;

    /** 操作用户名 */
    @Excel(name = "操作用户名")
    private String operUserName;

    /** 操作用户昵称 */
    @Excel(name = "操作用户昵称")
    private String operUserNickName;

    /** 操作IP */
    @Excel(name = "操作IP")
    private String operIp;

    /** 操作时间 */
    @Excel(name = "操作时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date operTime;

    /** 流转前状态（仅审核/归档/派发/完成等流转类操作有值，对应字典 req_status） */
    private String beforeStatus;

    /** 流转后状态（同上） */
    private String afterStatus;
}
