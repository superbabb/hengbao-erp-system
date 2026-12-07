package com.hengbao.file.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.HashMap;
import java.util.Map;

/**
 * 承载文件操作日志记录及其查询条件，包含版本、操作人和状态变化。
 * @author pigzhu
 */
@Data
@TableName("sys_file_oper_log")
public class FileLogRow {
    @TableId(type = IdType.INPUT)
    private String operId;
    private String fileId;
    private String versionId;
    private String projectName;
    private String businessType;
    @TableField(exist = false)
    private String businessTypeName;
    private String fileName;
    private String versionNumber;
    private Long fileSize;
    private String operType;
    private Long operUserId;
    private String operUserName;
    private String operUserNickName;
    private String operIp;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date operTime;
    private String beforeStatus;
    private String afterStatus;
    private String remark;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date updateTime;
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @TableField(exist = false)
    private Map<String, Object> params = new HashMap<>();
}
