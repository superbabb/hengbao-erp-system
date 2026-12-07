package com.hengbao.file.domain;

import java.util.regex.Pattern;

/**
 * 解析需求表文件名中的系列前缀和业务版本号。
 * @author pigzhu
 */
public record RequirementFileName(String prefix, String versionLabel, String versionDisplay) {
    private static final Pattern VERSION = Pattern.compile("([Vv]|(?<![A-Za-z])[Ss])(\\p{javaDigit}+(?:[.\\p{javaDigit}]*))");

    /**
     * 取文件名中最后一个受支持的 V 或 S 版本标识。
     * @param name 带扩展名的文件名
     * @return 系列前缀、数字版本和带字母的展示版本
     */
    public static RequirementFileName parse(String name) {
        if (name == null || name.isEmpty()) {
            return new RequirementFileName("", null, null);
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        int index = -1;
        String letter = null;
        String label = null;
        var matcher = VERSION.matcher(base);
        while (matcher.find()) {
            index = matcher.start();
            letter = matcher.group(1);
            label = matcher.group(2).replaceFirst("\\.+$", "");
        }
        return index < 0 ? new RequirementFileName(base, null, null)
                : new RequirementFileName(base.substring(0, index), label, letter + label);
    }
}
