package com.hengbao.file.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import lombok.Data;

/**
 * 映射文件或版本的作废申请及审批记录。
 * @author pigzhu
 */
@Data
@TableName("sys_file_audit")
public class FileAuditRow {
    @TableId(type = IdType.INPUT)
    private String auditId;
    private String fileId;
    private String versionId;
    private String fileName;
    private String projectName;
    private String versionNumber;
    private Long applyUserId;
    private String applyUserName;
    private String applyUserNickName;
    private Long auditUserId;
    private String auditUserName;
    private String auditUserNickName;
    private String auditStatus;
    private String applyReason;
    private String auditRemark;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date updateTime;
    @JsonIgnore
    @TableField(exist = false)
    private Map<String, Object> params = new HashMap<>();
}
