package com.hengbao.file.domain;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;

/**
 * 承载项目概览，包含需求数、任务进度、项目状态和基础信息。
 * @author pigzhu
 */
@Data
public class ProjectOverview {
    private String projectId;
    private String projectName;
    private String delFlag;
    private Integer fileCount;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date lastAssignTime;
    private Integer taskCount;
    private Integer doneCount;
    private Integer unknownCount;
    private String projectStatus;
    private String projectType;
    private String category;
    private String orderNo;
    private String remark;
    private String createBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date updateTime;
}
