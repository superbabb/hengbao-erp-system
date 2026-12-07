package com.hengbao.file.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.util.Date;
import lombok.Data;

/**
 * 表示发布组合中的一张需求及其版本、审批状态和组合内顺序。
 * @author pigzhu
 */
@Data
public class PublishComboItem {
    private String itemId;
    private String comboId;
    private Integer elemSeq;
    private String fileId;
    private String versionId;
    private String fileName;
    private String reqCode;
    private String auditStatus;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private Date createTime;
}
