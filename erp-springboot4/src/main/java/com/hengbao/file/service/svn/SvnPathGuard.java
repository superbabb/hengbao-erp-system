package com.hengbao.file.service.svn;

import java.util.ArrayList;
import java.util.List;

import com.hengbao.file.config.SvnProperties;
import okhttp3.HttpUrl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 规范化 SVN 地址，检查仓库来源和允许访问的路径范围。
 * @author pigzhu
 */
@Component
public class SvnPathGuard
{
    @Autowired
    private SvnProperties props;

    /**
     * 将 HTTP 地址或 svn/ 路径转换为规范化的绝对地址。
     * @param raw 原始 SVN 地址或 svn/ 路径
     * @return 规范化地址，格式无法识别时为 null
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
        if (s.startsWith("svn/") || s.startsWith("/svn/"))
        {
            HttpUrl base = HttpUrl.parse(java.util.Objects.toString(props.getBaseUrl(), ""));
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
     * 检查仓库来源、URL 组成及规范化路径是否符合访问限制。
     * @param absUrl 待检查的绝对地址
     * @return 拒绝访问的原因，校验通过时为 null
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
        HttpUrl base = HttpUrl.parse(java.util.Objects.toString(props.getBaseUrl(), ""));
        if (base == null)
        {
            return "仓库地址未配置";
        }
        if (!base.scheme().equals(uri.scheme()) || !base.host().equalsIgnoreCase(uri.host())
                || !uri.username().isEmpty() || !uri.password().isEmpty()
                || uri.query() != null || uri.fragment() != null)
        {
            return "主机不在允许范围";
        }
        if (base.port() != uri.port())
        {
            return "端口不在允许范围";
        }
        String encodedPath = uri.encodedPath();
        if (java.util.regex.Pattern.compile("(?i)%(?:2f|5c|25|00)").matcher(encodedPath).find()) {
            return "资源路径无效";
        }
        String path = normalizePath(encodedPath);
        List<String> prefixes = props.getAllowedPrefixes();
        if (prefixes == null || prefixes.isEmpty())
        {
            return "未配置允许访问的路径前缀";
        }
        for (String prefix : prefixes)
        {
            if (prefix == null || !prefix.startsWith("/") || "/".equals(prefix)) {
                continue;
            }
            String allowed = normalizePath(prefix);
            if (!"/".equals(allowed) && (path.equals(allowed)
                    || path.startsWith(allowed.endsWith("/") ? allowed : allowed + "/")))
            {
                return null;
            }
        }
        return "路径不在允许范围";
    }

        /**
         * 折叠斜杠和点路径段，并还原编码形式的点。
         * @param path 待规范化的仓库路径
         * @return 以斜杠开头的路径，保留非根路径末尾斜杠
         */
        static String normalizePath(String path)
    {
        if (path == null || path.isEmpty())
        {
            return "/";
        }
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
     * 移除仓库根路径前缀并保留资源路径中已有的 URL 编码。
     * @param absUrl SVN 资源绝对地址
     * @return 无前导斜杠的资源路径，地址无法解析时为空字符串
     */
    public String toRepoPath(String absUrl)
    {
        HttpUrl u = HttpUrl.parse(absUrl);
        HttpUrl base = HttpUrl.parse(java.util.Objects.toString(props.getBaseUrl(), ""));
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
