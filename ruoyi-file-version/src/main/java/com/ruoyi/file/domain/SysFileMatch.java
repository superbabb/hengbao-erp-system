package com.ruoyi.file.domain;

import java.util.Date;

import lombok.Data;

/**
 * 文件新旧匹配组 sys_file_match
 * <p>
 * 一行 = 一个匹配组。旧文件（doc/docx）通过 sys_file.match_id 挂到组上；
 * 新文件（xls/xlsx）由 new_file_id 定位。
 *
 * @author ruoyi
 */
@Data
public class SysFileMatch
{
    private String matchId;

    /** 新文件（xls/xlsx）的 file_id；商务组为空 */
    private String newFileId;

    /** 1 新旧配对 / 2 商务（旧文件无新版）/ 3 仅新（新文件无旧版） */
    private String matchType;

    /** 所属文件夹 */
    private String folderId;

    private String delFlag;

    private String createBy;

    private Date createTime;
}
