package com.hengbao.file.service.svn;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import com.hengbao.file.config.SvnProperties;
import com.hengbao.file.domain.vo.SvnEntryVo;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * 通过 WebDAV 和 HTTP 读取 SVN 目录及文件，统一处理认证和响应解析。
 * @author pigzhu
 */
@Slf4j
@Component
public class SvnClient
{
    @Autowired
    private SvnProperties props;

    @Autowired
    private SvnPathGuard guard;

    private volatile OkHttpClient client;

    /**
     * 按 SVN 超时配置延迟创建并复用 HTTP 客户端。
     * @return 禁用重定向的 OkHttp 客户端
     */
    private OkHttpClient client()
    {
        OkHttpClient c = client;
        if (c == null)
        {
            synchronized (this)
            {
                c = client;
                if (c == null)
                {
                    c = new OkHttpClient.Builder()
                            .connectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()))
                            .readTimeout(Duration.ofMillis(props.getReadTimeoutMs()))
                            .followRedirects(false)
                            .followSslRedirects(false)
                            .build();
                    client = c;
                }
            }
        }
        return c;
    }

    /**
     * 列出目录的直接子项，响应失败时尝试去掉括号尾注后重查。
     * @param absUrl 经校验的 SVN 目录绝对地址
     * @return 目录内文件和子目录的元数据
     * @throws IOException 目录不可访问或读取失败
     */
    public List<SvnEntryVo> list(String absUrl) throws IOException
    {
        String base = absUrl.endsWith("/") ? absUrl : absUrl + "/";
        List<SvnEntryVo> rows = propfind(base);
        if (rows == null)
        {
            String alt = stripTrailingNote(base);
            if (alt != null && guard.rejectReason(alt) == null)
            {
                rows = propfind(alt.endsWith("/") ? alt : alt + "/");
            }
        }
        if (rows == null)
        {
            throw new IOException("SVN 目录不存在或不可访问");
        }
        return rows;
    }

    /**
     * 发送深度为 1 的 WebDAV PROPFIND 请求并解析结果。
     * @param depthUrl 待查询目录的 URL
     * @return 目录条目列表，HTTP 请求返回失败状态时为 null
     * @throws IOException 请求发送或响应读取、解析失败
     */
    private List<SvnEntryVo> propfind(String depthUrl) throws IOException
    {
        Request req = authed(new Request.Builder().url(resolveUrl(depthUrl)))
                .method("PROPFIND", RequestBody.create(new byte[0], null))
                .header("Depth", "1")
                .header("Content-Type", "text/xml; charset=utf-8")
                .build();
        try (Response resp = client().newCall(req).execute())
        {
            if (!resp.isSuccessful())
            {
                log.debug("[SVN] PROPFIND {} → HTTP {}", depthUrl, resp.code());
                return null;
            }
            ResponseBody body = resp.body();
            return body == null ? new ArrayList<>() : parseMultiStatus(body.byteStream(), depthUrl, basePath());
        }
    }

    /**
     * 打开 SVN 文件流，资源不存在时尝试去掉括号尾注后重查。
     * @param absUrl 经校验的 SVN 文件绝对地址
     * @return 成功的 HTTP 响应，调用方负责关闭
     * @throws IOException 文件不存在、不可访问或请求失败
     */
    public Response openStream(String absUrl) throws IOException
    {
        Response resp = client().newCall(authed(new Request.Builder().url(resolveUrl(absUrl))).get().build()).execute();
        if (resp.code() == 404)
        {
            String alt = stripTrailingNote(absUrl);
            if (alt != null && guard.rejectReason(alt) == null)
            {
                resp.close();
                resp = client().newCall(authed(new Request.Builder().url(resolveUrl(alt))).get().build()).execute();
            }
        }
        if (!resp.isSuccessful())
        {
            int code = resp.code();
            resp.close();
            throw new IOException(code == 404 ? "SVN 资源不存在（可能已移动或删除）"
                    : "SVN 文件访问失败：HTTP " + code);
        }
        return resp;
    }

        /**
         * 尝试移除 URL 最后一个非空路径段的括号尾注。
         * @param url 待处理的 URL
         * @return 移除尾注后的 URL，无可移除尾注或地址无效时为 null
         */
        static String stripTrailingNote(String url)
    {
        HttpUrl u = HttpUrl.parse(url);
        if (u == null)
        {
            return null;
        }
        java.util.List<String> segs = u.pathSegments();
        int idx = -1;
        for (int i = segs.size() - 1; i >= 0; i--)
        {
            if (!segs.get(i).isEmpty())
            {
                idx = i;
                break;
            }
        }
        if (idx < 0)
        {
            return null;
        }
        String last = segs.get(idx);
        String trimmed = stripBracketTail(last);
        if (trimmed == null || trimmed.equals(last))
        {
            return null;
        }
        HttpUrl.Builder b = u.newBuilder();
        b.removePathSegment(idx);
        b.addPathSegment(trimmed);
        return b.build().toString();
    }

    /**
     * 从路径末段截去形如括号注解的后缀。
     * @param s 解码后的路径末段
     * @return 截断后的路径段，找不到可去除的尾注时为 null
     */
    private static String stripBracketTail(String s)
    {
        int end = s.length();
        boolean stripped = false;
        while (end > 0)
        {
            char c = s.charAt(end - 1);
            if (c == ')' || c == '）' || c == '】' || c == '」')
            {
                end--;
                stripped = true;
                continue;
            }
            break;
        }
        if (!stripped)
        {
            return null;
        }
        for (int i = end - 1; i >= 0; i--)
        {
            char c = s.charAt(i);
            if (c == '(' || c == '（' || c == '【' || c == '「')
            {
                return i == 0 ? null : s.substring(0, i);
            }
            if (c == '/')
            {
                break;
            }
        }
        return null;
    }

    /**
     * 按字节上限完整读取文件内容。
     * @param absUrl 经校验的 SVN 文件绝对地址
     * @param maxBytes 允许读取的最大字节数
     * @return 文件字节数组，响应无正文时为空数组
     * @throws IOException 文件读取失败或实际大小超过上限
     */
    public byte[] readBytes(String absUrl, long maxBytes) throws IOException
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copyTo(absUrl, out, maxBytes);
        return out.toByteArray();
    }

    /**
     * 按字节上限将 SVN 响应流写入调用方提供的输出流。
     * @param absUrl 经校验的 SVN 文件绝对地址
     * @param out 目标输出流，由调用方关闭
     * @param maxBytes 允许写入的最大字节数
     * @throws IOException 文件传输失败或实际大小超过上限
     */
    public void copyTo(String absUrl, OutputStream out, long maxBytes) throws IOException
    {
        try (Response resp = openStream(absUrl))
        {
            ResponseBody body = resp.body();
            if (body == null)
            {
                return;
            }
            if (body.contentLength() > maxBytes)
            {
                throw new IOException("文件过大：" + body.contentLength() + " 字节");
            }
            try (InputStream in = body.byteStream())
            {
                byte[] buf = new byte[8192];
                long copied = 0;
                int n;
                while ((n = in.read(buf)) != -1)
                {
                    if (n > maxBytes - copied)
                    {
                        throw new IOException("文件超过上限 " + maxBytes + " 字节");
                    }
                    out.write(buf, 0, n);
                    copied += n;
                }
            }
        }
    }

    /**
     * 使用 HEAD 请求检查 SVN 仓库是否可访问。
     * @return 仓库返回成功状态时为 true
     */
    public boolean ping()
    {
        try
        {
            Request req = authed(new Request.Builder().url(resolveUrl(props.getBaseUrl()))).head().build();
            try (Response resp = client().newCall(req).execute())
            {
                return resp.isSuccessful();
            }
        }
        catch (Exception e)
        {
            log.warn("[SVN] 连通性检查失败：{}", e.getMessage());
            return false;
        }
    }

    /** 出站地址改写：base-url 前缀替换为 upstream-url；未配置时原样返回 */
    private String resolveUrl(String absUrl)
    {
        String up = props.getUpstreamUrl();
        String base = props.getBaseUrl();
        if (up == null || up.isEmpty() || base == null || base.isEmpty())
        {
            return absUrl;
        }
        String b = base.endsWith("/") ? base : base + "/";
        String u = up.endsWith("/") ? up : up + "/";
        if (absUrl.startsWith(b))
        {
            return u + absUrl.substring(b.length());
        }
        return absUrl;
    }

    /**
     * 在配置了 SVN 凭据时附加 HTTP Basic 认证头。
     * @param b 待设置认证的请求构建器
     * @return 同一个请求构建器
     */
    private Request.Builder authed(Request.Builder b)
    {
        if (props.getUsername() != null && props.getPassword() != null
                && !props.getPassword().isEmpty())
        {
            b.header("Authorization",
                    Credentials.basic(props.getUsername(), props.getPassword(), StandardCharsets.UTF_8));
        }
        return b;
    }

    /**
     * 解析 WebDAV 多状态 XML，跳过目录自身并生成子项元数据。
     * @param in WebDAV XML 响应流
     * @param selfUrl 本次查询的目录地址
     * @param basePath 仓库根路径，用于生成相对路径
     * @return 含编码相对路径和解码显示名称的条目列表
     * @throws IOException XML 解析失败
     */
    private List<SvnEntryVo> parseMultiStatus(InputStream in, String selfUrl, String basePath) throws IOException
    {
        List<SvnEntryVo> list = new ArrayList<>();
        Document doc;
        try
        {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            DocumentBuilder db = f.newDocumentBuilder();
            doc = db.parse(in);
        }
        catch (Exception e)
        {
            throw new IOException("SVN 目录响应解析失败：" + e.getMessage(), e);
        }

        String selfPath = decodePath(pathOf(selfUrl));
        NodeList responses = doc.getElementsByTagNameNS("*", "response");
        for (int i = 0; i < responses.getLength(); i++)
        {
            Element r = (Element) responses.item(i);
            String href = textOf(r, "href");
            if (href == null)
            {
                continue;
            }
            String decodedHref = URLDecoder.decode(href, StandardCharsets.UTF_8.name());
            if (samePath(URLDecoder.decode(pathOf(href), StandardCharsets.UTF_8.name()), selfPath))
            {
                continue;
            }
            SvnEntryVo vo = new SvnEntryVo();
            boolean collection = firstByLocalName(r, "collection") != null;
            vo.setDirectory(collection);
            /*
             * path 保留 href 的编码形式（%xx），与 SvnPathGuard.toRepoPath 同口径，
             * 面包屑上下钻才不会一段中文一段编码；name 单独解码供展示。
             */
            String path = href;
            if (path.startsWith(basePath))
            {
                path = path.substring(basePath.length());
            }
            path = stripLeadingSlash(path);
            vo.setPath(path);
            String decodedName = lastSegment(decodedHref);
            vo.setName(decodedName);
            if (!collection)
            {
                String len = textOfProp(r, "getcontentlength");
                vo.setSize(parseLong(len));
                vo.setExt(extOf(decodedName));
            }
            String lm = textOfProp(r, "getlastmodified");
            if (lm != null)
            {
                vo.setLastModified(parseHttpDate(lm));
            }
            list.add(vo);
        }
        return list;
    }

    /**
     * 读取指定本地名的首个后代元素文本。
     * @param parent 搜索起点元素
     * @param localName 忽略命名空间的元素本地名
     * @return 去除首尾空白后的文本，无匹配时为 null
     */
    private static String textOf(Element parent, String localName)
    {
        NodeList nl = parent.getElementsByTagNameNS("*", localName);
        if (nl.getLength() == 0)
        {
            return null;
        }
        String t = nl.item(0).getTextContent();
        return t == null ? null : t.trim();
    }

    /**
     * 从 WebDAV 响应的 prop 元素中读取指定属性文本。
     * @param response WebDAV response 元素
     * @param localName 忽略命名空间的属性元素本地名
     * @return 去除首尾空白后的属性文本，无匹配时为 null
     */
    private static String textOfProp(Element response, String localName)
    {
        NodeList props = response.getElementsByTagNameNS("*", "prop");
        for (int i = 0; i < props.getLength(); i++)
        {
            NodeList nl = ((Element) props.item(i)).getElementsByTagNameNS("*", localName);
            if (nl.getLength() > 0)
            {
                String t = nl.item(0).getTextContent();
                return t == null ? null : t.trim();
            }
        }
        return null;
    }

    /**
     * 查找指定本地名的首个后代元素。
     * @param parent 搜索起点元素
     * @param localName 忽略命名空间的元素本地名
     * @return 首个匹配节点，无匹配时为 null
     */
    private static Node firstByLocalName(Element parent, String localName)
    {
        NodeList nl = parent.getElementsByTagNameNS("*", localName);
        return nl.getLength() == 0 ? null : nl.item(0);
    }

    /**
     * 从 URL 提取保留编码的路径。
     * @param url 待解析 URL 或已有路径
     * @return 编码路径，URL 解析失败时为原值
     */
    private static String pathOf(String url)
    {
        try
        {
            HttpUrl u = HttpUrl.parse(url);
            return u == null ? url : u.encodedPath();
        }
        catch (Exception e)
        {
            return url;
        }
    }

    /**
     * 按 UTF-8 解码路径中的 URL 编码。
     * @param p 待解码路径
     * @return 解码结果，失败时为原值
     */
    private static String decodePath(String p)
    {
        try
        {
            return URLDecoder.decode(p == null ? "" : p, StandardCharsets.UTF_8.name());
        }
        catch (Exception e)
        {
            return p;
        }
    }

    /**
     * 比较两个路径，忽略末尾的单个斜杠。
     * @param a 第一个路径
     * @param b 第二个路径
     * @return 两个路径均非空值且处理后相同时为 true
     */
    private static boolean samePath(String a, String b)
    {
        if (a == null || b == null)
        {
            return false;
        }
        String x = a.endsWith("/") ? a.substring(0, a.length() - 1) : a;
        String y = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
        return x.equals(y);
    }

    /**
     * 移除仓库相对路径开头的斜杠。
     * @param s 待处理路径
     * @return 去掉全部前导斜杠后的路径
     */
    private static String stripLeadingSlash(String s)
    {
        String v = s;
        while (v.startsWith("/"))
        {
            v = v.substring(1);
        }
        return v;
    }

    /**
     * 取路径的最后一段，忽略末尾的单个斜杠。
     * @param path 待处理路径
     * @return 路径末段
     */
    private static String lastSegment(String path)
    {
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int i = p.lastIndexOf('/');
        return i >= 0 ? p.substring(i + 1) : p;
    }

    /**
     * 从名称提取小写扩展名。
     * @param name 文件名称
     * @return 小写扩展名，无扩展名时为空字符串
     */
    private static String extOf(String name)
    {
        if (name == null)
        {
            return "";
        }
        int i = name.lastIndexOf('.');
        return i < 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase();
    }

    /**
     * 解析 WebDAV 返回的长整数属性。
     * @param s 数值属性文本
     * @return 解析结果，缺失或格式错误时为 0
     */
    private static long parseLong(String s)
    {
        try
        {
            return s == null ? 0L : Long.parseLong(s.trim());
        }
        catch (NumberFormatException e)
        {
            return 0L;
        }
    }

    /**
     * 解析 WebDAV 返回的英文 HTTP 日期。
     * @param s HTTP 日期文本
     * @return 解析后的日期，格式错误时为 null
     */
    private static Date parseHttpDate(String s)
    {
        try
        {
            java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US);
            return f.parse(s);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    /**
     * 取得仓库根地址的编码路径并保留末尾斜杠。
     * @return 以斜杠收尾的仓库根路径，未配置时为 /
     */
    public String basePath()
    {
        String base = props.getBaseUrl();
        if (base == null || base.isEmpty())
        {
            return "/";
        }
        String p = pathOf(base);
        return p.endsWith("/") ? p : p + "/";
    }

    /**
     * 读取当前配置的 SVN 仓库根地址。
     * @return 仓库根地址配置值
     */
    public String baseUrl()
    {
        return props.getBaseUrl();
    }
}
