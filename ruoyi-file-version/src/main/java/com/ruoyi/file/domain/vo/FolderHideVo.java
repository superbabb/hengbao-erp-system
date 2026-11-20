package com.ruoyi.file.domain.vo;

import lombok.Data;

/**
 * 文件新旧匹配页 · 隐藏配置用的根文件夹行
 *
 * @author ruoyi
 */
@Data
public class FolderHideVo
{
    private String folderId;

    private String folderName;

    private String currentPath;

    /** '1' 已隐藏 */
    private String hidden;
}
