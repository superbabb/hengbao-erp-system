package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 文件管理表 sys_file
 * 
 * @author ruoyi
 */
@Data
public class FileManage extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 文件ID */
    private String fileId;

    /** 父文件夹ID */
    private String parentId;

    /** 项目ID */
    private String projectId;

    /** 项目名称 */
    private String projectName;

    /** 业务类型(制版文件等) */
    private String businessType;

    /** 文件名称 */
    private String fileName;

    /** 是否为文件夹(0:文件 1:文件夹) */
    private String isFolder;

    /** 文件类型 */
    private String fileType;

    /** 文件大小(字节) */
    private Long fileSize;

    /** 当前文件/文件夹的路径 */
    private String currentPath;

    /** 文件存储路径 */
    private String filePath;

    /** 删除标记(0:有效 1:已作废) */
    private String deleteFlag;

    /** 当前文件所使用的版本号 */
    private String versionId;

    /** 创建人昵称 */
    private String createByNickName;

    /** 当前版本删除标记(0:可下载 1:已作废) */
    private String currentVersionDeleteFlag;
    
    /** 是否有待审核的作废申请(0:无 1:有) */
    private String hasPendingAudit;
}
