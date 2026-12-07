package com.hengbao.file.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 承载文件、目录或组合查询结果及筛选条件，包含版本、审批状态和标签信息。
 * @author pigzhu
 */
@Data
@TableName("sys_file")
public class FileRow {
    @TableId(type = IdType.INPUT)
    private String fileId;
    private String parentId;
    private String projectId;
    private String projectName;
    @TableField(exist = false)
    private String businessType;
    @TableField(exist = false)
    private String rowType;
    @TableField(exist = false)
    private String comboId;
    @TableField(exist = false)
    private List<String> tags;
    private String fileName;
    private String isFolder;
    private String fileType;
    private Long fileSize;
    private String currentPath;
    private String filePath;
    private String deleteFlag;
    private String auditStatus;
    private String reqCode;
    private Long currentDevId;
    @TableField(exist = false)
    private String versionId;
    @TableField(exist = false)
    private String createByNickName;
    @TableField(exist = false)
    private String currentVersionDeleteFlag;
    @TableField(exist = false)
    private String currentVersionOriginalName;
    @TableField(exist = false)
    private String currentVersionNumber;
    @TableField(exist = false)
    private String currentVersionCreateBy;
    @TableField(exist = false)
    private String currentVersionCreateByNickName;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField(exist = false)
    private Date currentVersionCreateTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField(exist = false)
    private Date assignTime;
    @TableField(exist = false)
    private String hasPendingAudit;
    @TableField(exist = false)
    private String hasPendingVersion;
    @TableField(exist = false)
    private String matchedFlag;
    @TableField(exist = false)
    private String latestVersionAuditStatus;
    @TableField(exist = false)
    private Boolean isMatch;
    @TableField(exist = false)
    private Boolean hasMatch;
    private String createBy;
    private String updateBy;
    private String remark;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date updateTime;
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @TableField(exist = false)
    private Map<String, Object> params = new HashMap<>();
}
