package com.hengbao.file.domain;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;

/**
 * 表示需求的组级、人员级或组合级派发明细，包含进度和关闭信息。
 * @author pigzhu
 */
@Data
public class DispatchLine {
    private String assignId;
    private String assignLevel;
    private String fileId;
    private String groupCode;
    private String groupLabel;
    private String lineLabel;
    private String doneState;
    private String closeFlag;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date assignTime;
    private String assignByName;
    private String devUserNickName;
    private Long devUserId;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date closeTime;
    private String closeByName;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date finishTime;
    private Integer staffCount;
    private Integer staffOpen;
    private Integer taskTotal;
    private Integer taskOpen;
    private String taskLines;
    private String comboId;
    private String comboLabel;
    private Integer comboElemCount;
    private String comboStatus;
}
