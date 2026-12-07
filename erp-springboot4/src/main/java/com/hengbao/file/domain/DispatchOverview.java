package com.hengbao.file.domain;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;

/**
 * 表示需求派发总览的一行，包含需求信息、派发次数、组数和最近派发时间。
 * @author pigzhu
 */
@Data
public class DispatchOverview {
    private String fileId;
    private String fileName;
    private String reqCode;
    private String projectName;
    private String auditStatus;
    private Integer assignCount;
    private Integer groupCount;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date lastAssignTime;
}
