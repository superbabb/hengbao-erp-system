package com.ruoyi.file.domain.vo;

import lombok.Data;

/**
 * 文件新旧匹配页 · 文件夹内的单个文件
 *
 * @author ruoyi
 */
@Data
public class FolderFileVo
{
    private String fileId;

    private String fileName;

    /** 扩展名（小写）：doc / docx / xls / xlsx */
    private String fileType;

    /** old = doc/docx，new = xls/xlsx */
    private String fileRole;

    /** 所属文件夹 */
    private String folderId;

    /** 文件所属匹配组；未处理为 null */
    private String matchId;

    /** 所属组的类型：1 新旧配对 / 2 商务 / 3 仅新；未处理为 null */
    private String matchType;

    /** 是否已建组（已处理） */
    private String handled;
}
