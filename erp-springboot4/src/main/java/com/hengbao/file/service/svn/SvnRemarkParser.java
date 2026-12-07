package com.hengbao.file.service.svn;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 从需求备注提取 SVN 地址，清理句末标点，校验地址并去重。
 * @author pigzhu
 */
@Component
public class SvnRemarkParser
{
        private static final String TRAILING = "，。；、,;：:》>…";

    @Autowired
    private SvnPathGuard guard;

    /**
     * 按出现顺序提取、校验并去重备注中的 SVN 链接。
     * @param remark 需求备注文本
     * @return 通过访问校验的 SVN 地址列表
     */
    public List<String> extract(String remark)
    {
        List<String> result = new ArrayList<>();
        if (remark == null || remark.isEmpty())
        {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String line : remark.split("\\r?\\n"))
        {
            for (String raw : scanLine(line))
            {
                String abs = guard.normalize(raw);
                if (abs == null)
                {
                    continue;
                }
                if (guard.rejectReason(abs) != null)
                {
                    continue;
                }
                if (seen.add(abs))
                {
                    result.add(abs);
                }
            }
        }
        return result;
    }

    /**
     * 从一行备注中找出带有 SVN 路径段的 HTTP 地址候选。
     * @param line 单行备注文本
     * @return 清理行末标点后的候选地址列表
     */
    private List<String> scanLine(String line)
    {
        List<String> out = new ArrayList<>();
        if (line == null)
        {
            return out;
        }
        int from = 0;
        while (true)
        {
            int idx = line.indexOf("http://", from);
            int idx2 = line.indexOf("https://", from);
            if (idx < 0 || (idx2 >= 0 && idx2 < idx))
            {
                idx = idx2;
            }
            if (idx < 0)
            {
                break;
            }
            String seg = trimTrailing(line.substring(idx));
            if (seg.indexOf("/svn/") >= 0)
            {
                out.add(seg);
            }
            from = idx + Math.max(seg.length(), 7);
        }
        return out;
    }

    /**
     * 清除候选地址末尾的空白和备注标点。
     * @param s 待清理的候选地址
     * @return 移除末尾字符后的地址文本
     */
    private static String trimTrailing(String s)
    {
        String v = s;
        while (!v.isEmpty())
        {
            char c = v.charAt(v.length() - 1);
            if (Character.isWhitespace(c) || TRAILING.indexOf(c) >= 0)
            {
                v = v.substring(0, v.length() - 1);
                continue;
            }
            break;
        }
        return v;
    }
}
