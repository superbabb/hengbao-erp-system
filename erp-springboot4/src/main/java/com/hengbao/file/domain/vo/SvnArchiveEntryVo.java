package com.hengbao.file.domain.vo;

import lombok.Data;

/**
 * 表示 SVN 压缩包中的文件或目录条目，包含名称、大小和扩展名。
 * @author pigzhu
 */
@Data
public class SvnArchiveEntryVo
{
        private String name;

    private boolean directory;

        private long size;

        private String ext;

    /**
     * 设置条目名称，并同步更新扩展名。
     * @param name 压缩包内条目名称
     */
    public void setName(String name)
    {
        this.name = name;
        this.ext = extOf(name);
    }

    /**
     * 从压缩包条目的最后一段路径提取小写扩展名。
     * @param n 条目名称或相对路径
     * @return 小写扩展名，无扩展名时为空字符串
     */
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
