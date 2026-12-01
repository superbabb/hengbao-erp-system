package com.ruoyi.file.service.impl;

/**
 * 工业化生产单工具类。
 *
 * @author ruoyi
 */
public final class SysIndProductionSupport
{
    private SysIndProductionSupport()
    {
    }

    /**
     * 需求表名规范化：全角转半角、去扩展名、折叠空白、转小写。
     * <p>
     * 全角转半角的原因：SQL Server 中文排序规则把 {@code （} 与 {@code (} 视为相等，
     * 历史数据里同一个需求表存在全半角混用两种写法。
     * <p>
     * 与 {@code doc/归档/脚本/生成-工业化生产单导入.ps1} 的 {@code Get-ReqKey} 必须保持一致。
     *
     * @param s 原始需求表名
     * @return 规范化结果；入参为空时返回 null
     */
    public static String normalizeReqKey(String s)
    {
        if (s == null || s.trim().isEmpty())
        {
            return null;
        }
        String t = toHalfWidth(s.trim());
        t = t.replaceAll("(?i)\\.(docx?|xlsx?)$", "");
        t = t.replaceAll("\\s+", " ");
        t = t.trim().toLowerCase();
        return t.length() > 500 ? t.substring(0, 500) : t;
    }

    /**
     * 芯片型号规范化：全角转半角、去首尾空白。
     * <p>
     * 与导入脚本的 {@code Get-ChipKey} 必须保持一致。
     *
     * @param s 原始芯片型号
     * @return 规范化结果；入参为空时返回 null
     */
    public static String normalizeChipModel(String s)
    {
        if (s == null || s.trim().isEmpty())
        {
            return null;
        }
        return toHalfWidth(s.trim()).trim();
    }

    /**
     * 全角 ASCII 区（U+FF01-U+FF5E）转半角，全角空格转半角空格。
     *
     * @param s 原串
     * @return 转换结果
     */
    private static String toHalfWidth(String s)
    {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++)
        {
            char ch = s.charAt(i);
            if (ch >= 0xFF01 && ch <= 0xFF5E)
            {
                sb.append((char) (ch - 0xFEE0));
            }
            else if (ch == 0x3000)
            {
                sb.append(' ');
            }
            else
            {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
