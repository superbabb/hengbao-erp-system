package com.ruoyi.file.util;

/**
 * 文件名中的版本号解析结果。
 *
 * <p>一个文件名最多承载一个版本号，解析后拆成四段：</p>
 *
 * <pre>
 *   商务需求确认表V1.3_20251210.docx
 *   └──────┬──────┘│└┬┘└────┬─────┘
 *        prefix   letter label  尾部（不参与解析）
 *                  V    1.3
 * </pre>
 *
 * <p>判重只比较 {@link #getLabel()}，所以 {@code v1.0} 与 {@code V1.0} 视为同一版本；
 * 展示用 {@link #getDisplay()}，保留原始大小写。</p>
 *
 * @author ruoyi
 */
public final class VersionInfo
{
    /** 未识别到版本号时的唯一实例 */
    private static final VersionInfo NONE = new VersionInfo(null, null, null, -1);

    /** 版本号之前的部分（去扩展名）；无版本号时为去扩展名的全名 */
    private final String prefix;

    /** 版本前的字母，原样保留大小写：V / v / S / s */
    private final String letter;

    /** 版本数字，多段以点分隔，如 {@code 1.3} */
    private final String label;

    /** 版本号字母在去扩展名后的文件名中的下标；未识别为 -1 */
    private final int start;

    private VersionInfo(String prefix, String letter, String label, int start)
    {
        this.prefix = prefix;
        this.letter = letter;
        this.label = label;
        this.start = start;
    }

    /** 无版本号的结果 */
    static VersionInfo none(String prefix)
    {
        return new VersionInfo(prefix, null, null, -1);
    }

    static VersionInfo of(String prefix, String letter, String label, int start)
    {
        return new VersionInfo(prefix, letter, label, start);
    }

    /** 是否识别到版本号 */
    public boolean hasVersion()
    {
        return start >= 0;
    }

    /**
     * 版本号之前的部分，用于圈定同系列文件。
     * 无版本号时返回去扩展名后的全名。
     */
    public String getPrefix()
    {
        return prefix;
    }

    /** 版本前的字母，原样大小写；无版本号时返回 null */
    public String getLetter()
    {
        return letter;
    }

    /**
     * 版本数字，如 {@code 1.3}。判重比较的就是它。
     * 无版本号时返回 null。
     */
    public String getLabel()
    {
        return label;
    }

    /** 版本号字母的下标；无版本号时为 -1 */
    public int getStart()
    {
        return start;
    }

    /**
     * 展示用的版本名，如 {@code V1.3}。
     * 保留原始大小写，{@code s1.0} 显示为 {@code s1.0} 而不是 {@code V1.0}。
     *
     * @return 版本名；无版本号时返回 null
     */
    public String getDisplay()
    {
        return hasVersion() ? letter + label : null;
    }

    @Override
    public String toString()
    {
        return hasVersion()
                ? "VersionInfo{prefix='" + prefix + "', display='" + getDisplay() + "'}"
                : "VersionInfo{none, prefix='" + prefix + "'}";
    }
}
