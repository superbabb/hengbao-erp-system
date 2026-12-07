package com.hengbao.file.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 映射文件版本及展示所需的标签。
 * @author pigzhu
 */
@Data
@TableName("sys_file_version")
public class FileVersionRow {
    @TableId(type = IdType.INPUT)
    private String versionId;
    private String fileId;
    private String fileName;
    private String originalName;
    private String isCurrent;
    private String versionName;
    private String versionNumber;
    private String versionDesc;
    private Long fileSize;
    @JsonIgnore
    private String filePath;
    private Long downloadCount;
    private String remark;
    private String deleteFlag;
    private String auditStatus;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    private Date updateTime;
    @TableField(exist = false)
    private String createByNickName;
    @TableField(exist = false)
    private String hasPendingAudit;
    @TableField(exist = false)
    private List<String> tags;
}
