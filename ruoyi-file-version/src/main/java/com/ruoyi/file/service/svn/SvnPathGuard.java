package com.ruoyi.file.service.svn;

import java.util.ArrayList;
import java.util.List;

import com.ruoyi.file.config.SvnProperties;
import okhttp3.HttpUrl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * SVN 地址准入校验与规整。
 * <p>
 * 地址来自用户手填的工序备注，直接拿去请求就是 SSRF。判定原则：
 * <ol>
 *   <li>只允许 http 协议</li>
 *   <li>host 必须精确等于配置的仓库 host（不做后缀匹配，防 192.168.20.3.evil.com）</li>
 *   <li>port 必须与配置一致</li>
 *   <li>归一化后的路径必须以某个 allowed-prefix 开头</li>
 * </ol>
 * <p>
 * 解析用 okhttp 的 {@link HttpUrl}：备注里的地址常含中文和空格（如「硬件钱包 数研所送检」），
 * {@code java.net.URI} 会直接抛异常把这批合法地址误判成非法；HttpUrl 会按 URL 规范编码。
 */
@Component
public class SvnPathGuard
{
    @Autowired
    private SvnProperties props;

    /**
     * 把备注里抽出的地址规整成可请求的绝对地址。
     * <p>
     * 相对路径（备注里出现的 {@code svn/ind/...}）补全成仓库基址下的路径。
     *
     * @param raw 原始地址或相对路径
     * @return 规整并编码后的绝对地址；无法规整时返回 null
     */
    public String normalize(String raw)
    {
        if (raw == null)
        {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty())
        {
            return null;
        }
        if (s.startsWith("http://") || s.startsWith("https://"))
        {
            HttpUrl u = HttpUrl.parse(s);
            return u == null ? null : u.toString();
        }
        // 备注里的相对路径：svn/ind/tags/... 或 /svn/ind/...
        if (s.startsWith("svn/") || s.startsWith("/svn/"))
        {
            HttpUrl base = HttpUrl.parse(props.getBaseUrl());
            if (base == null)
            {
                return null;
            }
            String rest = s.startsWith("/") ? s.substring(1) : s;
            rest = rest.substring("svn/".length());
            HttpUrl u = base.newBuilder().addPathSegments(rest).build();
            return u.toString();
        }
        return null;
    }

    /**
     * 校验地址是否在允许范围内。
     *
     * @param absUrl 规整后的绝对地址
     * @return 不合法时返回原因，合法返回 null
     */
    public String rejectReason(String absUrl)
    {
        if (absUrl == null || absUrl.isEmpty())
        {
            return "地址为空";
        }
        HttpUrl uri = HttpUrl.parse(absUrl);
        if (uri == null)
        {
            return "地址格式非法";
        }
        if (!"http".equalsIgnoreCase(uri.scheme()))
        {
            return "只允许 http 协议";
        }
        HttpUrl base = HttpUrl.parse(props.getBaseUrl());
        if (base == null)
        {
            return "仓库地址未配置";
        }
        if (!base.host().equalsIgnoreCase(uri.host()))
        {
            return "主机不在允许范围";
        }
        if (base.port() != uri.port())
        {
            return "端口不在允许范围";
        }
        // 归一化后再比对前缀，防 ../ 穿越与重复斜杠绕过
        String path = normalizePath(uri.encodedPath());
        List<String> prefixes = props.getAllowedPrefixes();
        if (prefixes == null || prefixes.isEmpty())
        {
            // 配置缺失时拒绝一切，不静默放行
            return "未配置允许访问的路径前缀";
        }
        for (String prefix : prefixes)
        {
            if (path.startsWith(prefix))
            {
                return null;
            }
        }
        return "路径不在允许范围";
    }

    /**
     * 归一化绝对路径：消掉 {@code ..} 与 {@code .}，合并重复斜杠。
     * <p>
     * 不做这一步的话 {@code /svn/ind/../../etc} 能通过前缀检查。
     * 输入是已编码路径（含 %xx），按段拆分时不会误伤编码内容。
     */
    static String normalizePath(String path)
    {
        if (path == null || path.isEmpty())
        {
            return "/";
        }
        // 编码的 .. 也要还原再判断
        String p = path.replaceAll("(?i)%2e", ".");
        boolean trailingSlash = p.endsWith("/");
        java.util.Deque<String> stack = new java.util.ArrayDeque<>();
        for (String seg : p.split("/"))
        {
            if (seg.isEmpty() || ".".equals(seg))
            {
                continue;
            }
            if ("..".equals(seg))
            {
                if (!stack.isEmpty())
                {
                    stack.pop();
                }
                continue;
            }
            stack.push(seg);
        }
        List<String> parts = new ArrayList<>(stack);
        java.util.Collections.reverse(parts);
        StringBuilder sb = new StringBuilder();
        for (String seg : parts)
        {
            sb.append('/').append(seg);
        }
        if (sb.length() == 0)
        {
            return "/";
        }
        if (trailingSlash)
        {
            sb.append('/');
        }
        return sb.toString();
    }

    /**
     * 把绝对地址转成相对仓库根的路径，供面包屑与展示用。
     */
    public String toRepoPath(String absUrl)
    {
        HttpUrl u = HttpUrl.parse(absUrl);
        HttpUrl base = HttpUrl.parse(props.getBaseUrl());
        if (u == null || base == null)
        {
            return "";
        }
        String full = u.encodedPath();
        String basePath = base.encodedPath();
        if (!basePath.endsWith("/"))
        {
            basePath = basePath + "/";
        }
        String rel = full.startsWith(basePath) ? full.substring(basePath.length()) : full;
        while (rel.startsWith("/"))
        {
            rel = rel.substring(1);
        }
        return rel;
    }
}
