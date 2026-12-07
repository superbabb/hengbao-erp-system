package com.hengbao.file.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 承载开发任务资料、状态及工序明细。
 * @author pigzhu
 */
@Data
public class DevTaskRow {
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long taskId;
    private Long developUserId;
    private String taskNo;
    private String orderNo;
    private String projectName;
    private String projectId;
    private String projectType;
    private String category;
    private String developUserName;
    private String developUserNickName;
    private String taskStatus;
    private String groupCode;
    private String processCode;
    private String lineType;
    private String workerRemark;
    private String sourceFileId;
    private String sourceAssignId;
    private String comboId;
    @JsonIgnore
    private String attachPath;
    private String attachName;
    private String submitRemark;
    private String verifyBy;
    private String verifyName;
    private String verifyRemark;
    private String closeBy;
    private String remark;
    private String createBy;
    private String updateBy;
    private String delFlag;
    private String latestDevNickName;
    private String latestDevUserName;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date orderTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date expectFinishTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date dispatchExpectTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date realFinishTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date acceptTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date verifyTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date closeTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date updateTime;
    private Integer fileCount;
    private Boolean lineAllDone;
    private List<DevProcessRow> processes;
    private List<java.util.Map<String,Object>> files;
}
