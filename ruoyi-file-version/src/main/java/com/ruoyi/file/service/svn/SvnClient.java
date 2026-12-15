package com.ruoyi.file.service.svn;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import com.ruoyi.file.config.SvnProperties;
import com.ruoyi.file.domain.vo.SvnEntryVo;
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
 * VisualSVN 访问客户端。
 * <p>
 * 走 WebDAV：{@code PROPFIND Depth:1} 列目录，{@code GET} 取文件流。
 * 响应里的 href 是 URL 编码的，用页面的展示名需要解码。
 */
@Slf4j
@Component
public class SvnClient
{
    @Autowired
    private SvnProperties props;

    private volatile OkHttpClient client;

    /** 未配置密码的告警只打一次，避免每次请求刷日志 */
    private volatile boolean warnedNoPassword;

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
                            // 不跟随重定向：避免被引导到白名单外的主机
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
     * 目录列表。返回结果不含自身那一行。
     *
     * @param absUrl 绝对地址（已过 {@link SvnPathGuard#rejectReason}）
     */
    public List<SvnEntryVo> list(String absUrl) throws IOException
    {
        String base = absUrl.endsWith("/") ? absUrl : absUrl + "/";
        int[] status = { -1 };
        List<SvnEntryVo> rows = propfindOrNull(base, status);
        if (rows == null)
        {
            // 备注里常写成「地址(说明)」，尾括号是注释而非路径；404 时去掉再试
            String alt = stripTrailingNote(base);
            if (alt != null)
            {
                rows = propfindOrNull(alt.endsWith("/") ? alt : alt + "/", status);
            }
        }
        if (rows == null)
        {
            throw new IOException(describeFailure(status[0], base));
        }
        return rows;
    }

    /**
     * 一次 PROPFIND；网络层异常翻译成可读消息后抛出，HTTP 非 2xx 记下状态码返回 null。
     */
    private List<SvnEntryVo> propfindOrNull(String depthUrl, int[] status) throws IOException
    {
        try
        {
            return propfind(depthUrl, status);
        }
        catch (java.net.SocketTimeoutException e)
        {
            throw new SvnUnavailableException("连接 SVN 服务器超时（" + hostOf(depthUrl)
                    + "），该地址从服务器侧不可达", e);
        }
        catch (java.net.ConnectException e)
        {
            throw new SvnUnavailableException("无法连接 SVN 服务器（" + hostOf(depthUrl) + "）", e);
        }
        catch (java.net.UnknownHostException e)
        {
            throw new SvnUnavailableException("无法解析 SVN 服务器地址（" + hostOf(depthUrl) + "）", e);
        }
    }

    /** 按 HTTP 状态码给出失败原因；未拿到状态码时是网络层问题 */
    private static String describeFailure(int status, String url)
    {
        if (status == 404)
        {
            return "SVN 目录不存在：地址可能已移动或删除";
        }
        if (status == 401 || status == 403)
        {
            return "SVN 认证失败或该账号无访问权限";
        }
        if (status > 0)
        {
            return "SVN 返回 HTTP " + status;
        }
        return "SVN 目录不存在或不可访问（" + hostOf(url) + "）";
    }

    /** 地址的 host:port，用于错误提示 */
    private static String hostOf(String url)
    {
        HttpUrl u = HttpUrl.parse(url);
        return u == null ? url : u.host() + ":" + u.port();
    }

    /** 一次 PROPFIND；失败返回 null，便于调用方回退 */
    private List<SvnEntryVo> propfind(String depthUrl, int[] status) throws IOException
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
                status[0] = resp.code();
                log.debug("[SVN] PROPFIND {} → HTTP {}", depthUrl, resp.code());
                return null;
            }
            ResponseBody body = resp.body();
            return body == null ? new ArrayList<>() : parseMultiStatus(body.byteStream(), depthUrl, basePath());
        }
    }

    /** 取文件流；调用方负责关闭 */
    public Response openStream(String absUrl) throws IOException
    {
        Response resp = executeGet(absUrl);
        if (resp.code() == 404)
        {
            String alt = stripTrailingNote(absUrl);
            if (alt != null)
            {
                resp.close();
                resp = executeGet(alt);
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

    /** GET 一次；网络层异常翻译成 SvnUnavailableException，与「资源不存在」区分 */
    private Response executeGet(String url) throws IOException
    {
        try
        {
            return client().newCall(authed(new Request.Builder().url(resolveUrl(url))).get().build()).execute();
        }
        catch (java.net.SocketTimeoutException e)
        {
            throw new SvnUnavailableException("连接 SVN 服务器超时（" + hostOf(url)
                    + "），该地址从服务器侧不可达", e);
        }
        catch (java.net.ConnectException e)
        {
            throw new SvnUnavailableException("无法连接 SVN 服务器（" + hostOf(url) + "）", e);
        }
        catch (java.net.UnknownHostException e)
        {
            throw new SvnUnavailableException("无法解析 SVN 服务器地址（" + hostOf(url) + "）", e);
        }
    }

    /**
     * 去掉路径末尾的中文/英文括号注释。
     * <p>
     * 备注里常见 {@code .../x.zip(台州银行双算法数据处理.zip)}：括号内是人工说明，
     * 不属于路径。只在未匹配到资源时作为回退尝试，不影响正常文件名里的括号。
     *
     * @return 去括号后的地址；没有可去的尾括号时返回 null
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
     * 若字符串以括号注释结尾，返回去掉注释后的部分；否则 null。
     * 入参是已解码的路径段，中文括号可直接比较。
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

    /** 取文件内容（限流，供压缩包清单与预览用） */
    public byte[] readBytes(String absUrl, long maxBytes) throws IOException
    {
        try (Response resp = openStream(absUrl))
        {
            ResponseBody body = resp.body();
            if (body == null)
            {
                return new byte[0];
            }
            if (body.contentLength() > maxBytes)
            {
                throw new IOException("文件过大：" + body.contentLength() + " 字节");
            }
            try (InputStream in = body.byteStream())
            {
                byte[] buf = new byte[8192];
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                int n;
                while ((n = in.read(buf)) != -1)
                {
                    out.write(buf, 0, n);
                    if (out.size() > maxBytes)
                    {
                        throw new IOException("文件超过上限 " + maxBytes + " 字节");
                    }
                }
                return out.toByteArray();
            }
        }
    }

    /** 探活：HEAD 仓库根，能通即返回 true */
    public boolean ping()
    {
        return pingStatus() == 0;
    }

    /**
     * 连通性探测。
     *
     * @return 0=可访问；-1=网络异常；>0=SVN 返回的 HTTP 状态码（401/403 即认证失败）
     */
    public int pingStatus()
    {
        try
        {
            Request req = authed(new Request.Builder().url(resolveUrl(props.getBaseUrl()))).head().build();
            try (Response resp = client().newCall(req).execute())
            {
                return resp.isSuccessful() ? 0 : resp.code();
            }
        }
        catch (Exception e)
        {
            log.warn("[SVN] 连通性检查失败：{}", e.getMessage());
            return -1;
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

    private Request.Builder authed(Request.Builder b)
    {
        String user = props.getUsername();
        String pass = props.getPassword();
        if (user != null && pass != null && !pass.isEmpty())
        {
            b.header("Authorization", Credentials.basic(user, pass, StandardCharsets.UTF_8));
        }
        else if (!warnedNoPassword)
        {
            warnedNoPassword = true;
            log.warn("[SVN] 未配置 SVN 密码（环境变量 SVN_PASS），请求不带认证，SVN 将返回 401");
        }
        return b;
    }

    /**
     * 解析 WebDAV multistatus。
     * <p>
     * 命名空间忽略本地名前缀匹配：不同服务器给的 prefix 不一样，
     * 但 resourcetype / collection / getcontentlength 这些本地名是稳定的。
     */
    private List<SvnEntryVo> parseMultiStatus(InputStream in, String selfUrl, String basePath) throws IOException
    {
        List<SvnEntryVo> list = new ArrayList<>();
        Document doc;
        try
        {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            // 禁外部实体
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
            // 目录行的 href 与请求的目录相同，跳过自身；两边都解码后比，避免 %xx 大小写差异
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

    /** 只在 prop 里找，避免把 response 层的东西当成属性 */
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

    private static Node firstByLocalName(Element parent, String localName)
    {
        NodeList nl = parent.getElementsByTagNameNS("*", localName);
        return nl.getLength() == 0 ? null : nl.item(0);
    }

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

    private static String stripLeadingSlash(String s)
    {
        String v = s;
        while (v.startsWith("/"))
        {
            v = v.substring(1);
        }
        return v;
    }

    private static String lastSegment(String path)
    {
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int i = p.lastIndexOf('/');
        return i >= 0 ? p.substring(i + 1) : p;
    }

    private static String extOf(String name)
    {
        if (name == null)
        {
            return "";
        }
        int i = name.lastIndexOf('.');
        return i < 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase();
    }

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

    /** 仓库基址的路径部分，带结尾斜杠，如 /svn/ */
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

    /** 供控制器判断配置是否可用 */
    public String baseUrl()
    {
        return props.getBaseUrl();
    }
}
