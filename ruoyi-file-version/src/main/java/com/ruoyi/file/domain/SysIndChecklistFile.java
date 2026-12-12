package com.ruoyi.file.domain;

import lombok.Data;

/**
 * 工业化检查表的 SVN 文件条目 sys_ind_checklist_file
 * <p>
 * 旧系统 XT_SCM_CHECKLISTINFO 导入，一个检查表对应多条。
 *
 * @author ruoyi
 */
@Data
public class SysIndChecklistFile
{
    private String fileId;

    /** 所属检查表 */
    private String checklistId;

    /** 检查表编号，冗余便于按旧编号查 */
    private String checkCode;

    /** 文件名 */
    private String fileName;

    /** 完整 SVN 地址 */
    private String svnUrl;

    /** 旧系统 CKID，用于保持原顺序 */
    private Integer sortNo;

    private String delFlag;
}
