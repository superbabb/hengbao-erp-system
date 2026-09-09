package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.List;

/**
 * 文件版本表 sys_file_version
 * 
 * @author ruoyi
 */
@Data
public class FileVersion extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 版本ID */
    private String versionId;

    /** 文件ID */
    private String fileId;

    /** 文件名称 */
    private String fileName;

    /** 版本名称 */
    private String versionName;

    /** 版本描述 */
    private String versionDesc;

    /** 版本号(如: 1.0.0) */
    private String versionNumber;

    /** 版本文件存储路径 */
    private String filePath;

    /** 版本文件大小(字节) */
    private Long fileSize;

    /** 是否当前版本(0:否 1:是) */
    private String isCurrent;

    /** 删除标记(0:有效 1:已作废) */
    private String deleteFlag;

    /** 下载次数 */
    private Integer downloadCount;

    /** 标签值列表（dict_value）。当前阶段为文件级标签，所有版本共享；未来改为版本级独立管理 */
    private List<String> tags;
}
