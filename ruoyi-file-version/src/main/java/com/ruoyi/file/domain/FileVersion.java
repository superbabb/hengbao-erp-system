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

    /** 文件名称（版本物理名，含时间戳与版本序号） */
    private String fileName;

    /** 原始文件名（上传时的文件名，含扩展名，用于列表展示） */
    private String originalName;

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

    /**
     * 版本审核状态：10 待审核 / 20 已驳回 / 30 审核通过 / 40 已归档
     * <p>
     * 与 {@code sys_file.audit_status} 的区别：
     * 本字段只承载**审核流转**（10/20/30/40），不含开发阶段的 50/60；
     * 文件级状态则是「最新已归档版本的状态」再叠加派发流转。
     * <p>
     * 设计意图（T28）：已归档需求提交新版本时，新版本进入 10，
     * 而文件级状态保持 40 —— 保证项目下载页仍展示旧版本，不泄露未审核内容。
     * 参见 {@code doc/T28-已归档需求提交新版本-设计说明.md}。
     */
    private String auditStatus;

    /** 删除标记(0:有效 1:已作废) */
    private String deleteFlag;

    /** 下载次数 */
    private Integer downloadCount;

    /** 标签值列表（dict_value）。当前阶段为文件级标签，所有版本共享；未来改为版本级独立管理 */
    private List<String> tags;
}
