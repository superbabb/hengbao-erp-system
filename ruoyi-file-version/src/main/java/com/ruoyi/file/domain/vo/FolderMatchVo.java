package com.ruoyi.file.domain.vo;

import lombok.Data;

/**
 * 文件新旧匹配页 · 文件夹行
 *
 * @author ruoyi
 */
@Data
public class FolderMatchVo
{
    private String folderId;

    private String folderName;

    private String currentPath;

    /** 文件夹下 .doc/.docx 数量 */
    private Integer oldCount;

    /** 文件夹下 .xls/.xlsx 数量 */
    private Integer newCount;

    /** 旧文件中已配对的数量 */
    private Integer matchedOldCount;

    /** 新文件中已建组的数量 */
    private Integer handledNewCount;

    /** 完成标记：'1' 两侧都没有未处理的文件（实时计算） */
    private String matchFlag;
}
