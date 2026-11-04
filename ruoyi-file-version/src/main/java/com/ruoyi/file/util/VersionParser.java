package com.ruoyi.file.util;

/**
 * 文件名版本号解析。全系统唯一入口 —— 判重、圈定同系列、展示版本名都走这里。
 *
 * <p>支持的写法（大小写均可）：</p>
 *
 * <pre>
 *   商务需求确认表V1.0.docx          → V  1.0
 *   商务需求确认表v1.0.docx          → v  1.0
 *   商务需求确认表V1.2.3.docx        → V  1.2.3
 *   商务需求确认表V1.6_DP升级.doc    → V  1.6      （下划线不是版本的一部分）
 *   商务《...UICS2021贷记_S1.5》.xlsx → S  1.5
 *   V1.0测试文档.docx                → V  1.0      （字母在开头也认）
 * </pre>
 *
 * <p>规则：</p>
 * <ol>
 *   <li>字母为 {@code V/v/S/s}，且紧跟数字；</li>
 *   <li>取最后一个匹配位置（文件名尾部通常是版本）；</li>
 *   <li>{@code S/s} 前面不能是英文字母 —— {@code UICS2021}、{@code VISA} 里的 S
 *       属于产品名，不是版本号。汉字不算字母，所以 {@code 借记卡S1.5} 能识别；</li>
 *   <li>版本数字只吃数字和点，遇到下划线、横线、汉字即止。</li>
 * </ol>
 *
 * @author ruoyi
 */
public final class VersionParser
{
    private VersionParser()
    {
    }

    /**
     * 解析文件名中的版本号。
     *
     * @param fileName 展示文件名（可带扩展名）
     * @return 解析结果，不会为 null
     */
    public static VersionInfo parse(String fileName)
    {
        if (fileName == null || fileName.isEmpty())
        {
            return VersionInfo.none("");
        }
        // 去扩展名：只认最后一个点，且点不在首位（.gitignore 这类不应被截）
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;

        int cut = -1;
        char cutLetter = 0;
        for (int i = 0; i < base.length() - 1; i++)
        {
            char c = base.charAt(i);
            boolean isV = (c == 'V' || c == 'v');
            boolean isS = (c == 'S' || c == 's');
            if (!isV && !isS)
            {
                continue;
            }
            if (!Character.isDigit(base.charAt(i + 1)))
            {
                continue;
            }
            // S 前是英文字母时属于单词内部（UICS2021），不是版本号
            if (isS && i > 0 && isAsciiLetter(base.charAt(i - 1)))
            {
                continue;
            }
            cut = i;          // 持续覆盖，最终停在最后一个
            cutLetter = c;
        }
        if (cut < 0)
        {
            return VersionInfo.none(base);
        }

        // 版本数字：只吃数字和点
        int end = cut + 1;
        while (end < base.length()
                && (Character.isDigit(base.charAt(end)) || base.charAt(end) == '.'))
        {
            end++;
        }
        String label = base.substring(cut + 1, end);
        // 去掉尾部多余的点（如 V1. → 1）
        while (label.endsWith("."))
        {
            label = label.substring(0, label.length() - 1);
        }
        if (label.isEmpty())
        {
            return VersionInfo.none(base);
        }
        return VersionInfo.of(base.substring(0, cut), String.valueOf(cutLetter), label, cut);
    }

    /**
     * 是否英文字母。
     * <p>
     * 不用 {@link Character#isLetter}：它对汉字也返回 true，
     * 会把「借记卡S1.5」误挡掉。产品名（UICS、VISA 等）都是 ASCII。
     */
    private static boolean isAsciiLetter(char c)
    {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }
}
