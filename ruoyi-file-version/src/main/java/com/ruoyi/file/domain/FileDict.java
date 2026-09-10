package com.ruoyi.file.domain;

import lombok.Data;
import java.util.Date;

/**
 * 文件标签关联对象 file_dict
 *
 * @author ruoyi
 */
@Data
public class FileDict
{
    /** 标签关联ID */
    private String fileTagId;

    /** 文件ID */
    private String fileId;

    /** 版本ID（为空表示文件级标签；非空表示版本级标签） */
    private String versionId;

    /** 标签值（对应 sys_dict_data.dict_value，字典类型 sys_business_type） */
    private String dictValue;

    /** 创建者 */
    private String createBy;

    /** 创建时间 */
    private Date createTime;
}
