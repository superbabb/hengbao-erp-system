package com.ruoyi.file.domain.vo;

import lombok.Data;

/**
 * 压缩包内的一个条目。
 */
@Data
public class SvnArchiveEntryVo
{
    /** 包内路径（含目录层级） */
    private String name;

    private boolean directory;

    /** 解压后字节数；未知为 0 */
    private long size;

    /** 扩展名（小写，不含点）；目录为空 */
    private String ext;

    public void setName(String name)
    {
        this.name = name;
        this.ext = extOf(name);
    }

    private static String extOf(String n)
    {
        if (n == null)
        {
            return "";
        }
        int i = n.lastIndexOf('.');
        int slash = n.lastIndexOf('/');
        if (i < 0 || i < slash || i == n.length() - 1)
        {
            return "";
        }
        return n.substring(i + 1).toLowerCase();
    }
}
