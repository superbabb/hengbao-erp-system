package com.hengbao.file.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Date;
import lombok.Data;

/**
 * 承载工序状态、执行人和附件信息。
 * @author pigzhu
 */
@Data
public class DevProcessRow {
    private String processId;
    private String fileId;
    private String assignId;
    private String lineType;
    private String processCode;
    private String processName;
    private String needAttach;
    private String status;
    @JsonIgnore
    private String attachPath;
    private String attachName;
    private String devUserName;
    private String devUserNickName;
    private String devRemark;
    private String verifyBy;
    private String verifyName;
    private String verifyRemark;
    private String packageName;
    private String createBy;
    private String reqCode;
    private String projectName;
    private String currentPath;
    private String taskNo;
    private String fileName;
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long taskId;
    private Long devUserId;
    private Integer seqNo;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date devFinishTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date verifyTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
}
