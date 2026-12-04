package com.ruoyi.file.service.svn;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 从工序备注里抽取 SVN 资源地址。
 * <p>
 * 备注是人写的，形如：
 * <pre>
 *   江阴银行...，FM1280-3362-C2，请安排测试。
 *
 *   1、社保脚本：http://192.168.20.3/svn/ind/branches/.../script/FM1280-3369-C3
 *   2、一卡通：   http://192.168.20.3/svn/ind/branches/.../src/HBW0001_无锡交通部一卡通.zip
 * </pre>
 * 地址可能含中文、空格、括号、加号，也可能只写到目录。
 */
@Component
public class SvnRemarkParser
{
    /** 行尾需要剥掉的标点；但括号不在其中 —— 文件名本身可能带括号 */
    private static final String TRAILING = "，。；、,;：:》>…";

    @Autowired
    private SvnPathGuard guard;

    /**
     * 抽取备注里的全部 SVN 地址。
     *
     * @param remark 工序备注
     * @return 去重后的绝对地址（已编码），按出现顺序；无地址时返回空列表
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
                // 只保留仓库内的地址，备注里偶尔夹着无关链接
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
     * 单行内扫描所有 http 地址。
     * <p>
     * 取到行尾再剥尾部标点：URL 里可能有空格（「硬件钱包 数研所送检」），
     * 所以不能按空白截断。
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

    /** 去掉尾部空白与句读标点 */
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
