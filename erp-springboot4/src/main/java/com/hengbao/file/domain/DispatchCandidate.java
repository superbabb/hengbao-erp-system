package com.hengbao.file.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import lombok.Data;

/**
 * 承载待派发需求、发布组合和候选任务的文件归属。
 * @author pigzhu
 */
@Data
public class DispatchCandidate {
    private String assignId;
    private String processId;
    private String processName;
    private String fileId;
    private String versionId;
    private String assignByName;
    private String assignedGroups;
    private String taskNo;
    private String dispatchedLines;
    private String groupCode;
    private String fileName;
    private String fileNames;
    private String reqCode;
    private String projectName;
    private String projectId;
    private String currentPath;
    private String lineType;
    private String devUserName;
    private String devUserNickName;
    private String comboId;
    private String comboKey;
    private String comboLabel;
    private String fileIds;
    private String inProgress;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date assignTime;
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long taskId;
    private Long devUserId;
    private Integer taskFileCount;
    private Integer devUserCount;
    private Integer projectFileCount;
    private Integer comboHasTask;
    private Integer comboFileCount;
}
