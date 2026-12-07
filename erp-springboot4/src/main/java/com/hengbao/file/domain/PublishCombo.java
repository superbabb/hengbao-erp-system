package com.hengbao.file.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 表示发布组合，包含成员需求、派发记录和关闭状态。
 * @author pigzhu
 */
@Data
public class PublishCombo {
    private String comboId;
    private String comboKey;
    private String comboLabel;
    private Integer elemCount;
    private String industrialCode;
    private String status;
    private String assignId;
    private String assignBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date assignTime;
    private String groupCode;
    private String closeFlag;
    private String closeBy;
    private String closeByName;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date closeTime;
    private String closeRemark;
    private String delFlag;
    private String batchId;
    private List<PublishComboItem> items;
    private Boolean dispatchable;
    private String blockedReason;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
    private String createBy;
    private String remark;
}
