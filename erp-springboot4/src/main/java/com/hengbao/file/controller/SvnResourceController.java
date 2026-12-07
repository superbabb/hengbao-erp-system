package com.hengbao.file.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.file.config.SvnProperties;
import com.hengbao.file.domain.vo.SvnArchiveEntryVo;
import com.hengbao.file.domain.vo.SvnEntryVo;
import com.hengbao.file.service.svn.SvnClient;
import com.hengbao.file.service.svn.SvnPathGuard;
import com.hengbao.file.service.svn.SvnRemarkParser;
import com.hengbao.file.service.svn.SvnResourceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 提供 SVN 连通性查询、目录和文件预览、下载及缓存清理接口。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/svn")
public class SvnResourceController
{
    private static final Logger log = LoggerFactory.getLogger(SvnResourceController.class);

    @Autowired
    private SvnProperties props;

    @Autowired
    private SvnPathGuard guard;

    @Autowired
    private SvnClient svnClient;

    @Autowired
    private SvnResourceService resourceService;

    @Autowired
    private SvnRemarkParser remarkParser;

    /**
     * 查询 SVN 功能状态、仓库连通性和缓存条数。
     * @return 包含仓库状态和缓存条数的响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/ping")
    public AjaxResult ping()
    {
        Map<String, Object> m = new HashMap<>();
        m.put("enabled", props.isEnabled());
        m.put("baseUrl", props.getBaseUrl());
        m.put("reachable", props.isEnabled() && svnClient.ping());
        m.put("dirCache", resourceService.dirCacheSize());
        m.put("archiveCache", resourceService.archiveCacheSize());
        return AjaxResult.success(m);
    }

    /**
     * 从需求备注提取可访问的 SVN 链接及名称。
     * @param remark 需求备注文本
     * @return 包含 SVN 地址、路径、名称和扩展名的列表响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/remark")
    public AjaxResult remark(String remark)
    {
        List<String> urls = props.isEnabled() ? remarkParser.extract(remark) : List.of();
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (String u : urls)
        {
            Map<String, Object> r = new HashMap<>();
            r.put("url", u);
            r.put("path", guard.toRepoPath(u));
            r.put("name", lastSegment(u));
            r.put("ext", extOf(lastSegment(u)));
            rows.add(r);
        }
        return AjaxResult.success(rows);
    }

    /**
     * 列出指定 SVN 目录的直接子项。
     * @param url SVN 绝对地址或仓库相对路径
     * @return 目录条目响应，地址无效或读取失败时为错误响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/list")
    public AjaxResult list(String url)
    {
        String abs = resolveAndCheck(url);
        if (abs == null)
        {
            return AjaxResult.error("地址为空或不在允许范围");
        }
        try
        {
            List<SvnEntryVo> rows = resourceService.list(abs);
            Map<String, Object> m = new HashMap<>();
            m.put("url", abs);
            m.put("path", guard.toRepoPath(abs));
            m.put("entries", rows);
            return AjaxResult.success(m);
        }
        catch (Exception e)
        {
            return AjaxResult.error("列目录失败");
        }
    }

    /**
     * 读取 SVN 内 ZIP 或 RAR 压缩包的目录。
     * @param url 压缩包的 SVN 地址或仓库相对路径
     * @return 压缩包条目及数量，读取失败时为错误响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/archive")
    public AjaxResult archive(String url)
    {
        String abs = resolveAndCheck(url);
        if (abs == null)
        {
            return AjaxResult.error("地址为空或不在允许范围");
        }
        String name = lastSegment(abs);
        String ext = extOf(name);
        if (!"zip".equals(ext) && !"rar".equals(ext))
        {
            return AjaxResult.error("只支持 zip 与 rar");
        }
        try
        {
            List<SvnArchiveEntryVo> rows = resourceService.archiveEntries(abs, name);
            Map<String, Object> m = new HashMap<>();
            m.put("name", name);
            m.put("count", rows.size());
            m.put("entries", rows);
            return AjaxResult.success(m);
        }
        catch (ServiceException e)
        {
            return AjaxResult.error(e.getMessage());
        }
        catch (Exception e)
        {
            return AjaxResult.error("读取压缩包失败");
        }
    }

    /**
     * 读取 SVN 文本文件的预览内容和字节上限。
     * @param url 文本文件的 SVN 地址或仓库相对路径
     * @return 文本预览响应，地址无效或读取失败时为错误响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/text")
    public AjaxResult text(String url)
    {
        String abs = resolveAndCheck(url);
        if (abs == null)
        {
            return AjaxResult.error("地址为空或不在允许范围");
        }
        try
        {
            String content = resourceService.readText(abs);
            Map<String, Object> m = new HashMap<>();
            m.put("name", lastSegment(abs));
            m.put("content", content);
            m.put("limit", SvnResourceService.TEXT_PREVIEW_MAX_BYTES);
            return AjaxResult.success(m);
        }
        catch (Exception e)
        {
            return AjaxResult.error("读取失败");
        }
    }

    /**
     * 将 SVN 文件流写入 HTTP 下载或内联预览响应。
     * @param url 文件的 SVN 地址或仓库相对路径
     * @param inline 取 1 时请求内联显示
     * @param response 承载文件内容或 HTTP 错误状态的响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/download")
    public void download(String url, String inline, HttpServletResponse response)
    {
        String abs = resolveAndCheck(url);
        if (abs == null)
        {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        try (okhttp3.Response resp = resourceService.open(abs))
        {
            String name = lastSegment(abs);
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20");
            response.setHeader("Content-Disposition",
                    ("1".equals(inline) ? "inline" : "attachment")
                            + "; filename*=UTF-8''" + encoded);
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType(contentTypeOf(extOf(name)));
            java.io.InputStream in = resp.body() == null
                    ? new java.io.ByteArrayInputStream(new byte[0])
                    : resp.body().byteStream();
            OutputStream out = response.getOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1)
            {
                out.write(buf, 0, n);
            }
            out.flush();
        }
        catch (IOException e)
        {
            log.warn("[SVN] 下载失败 {}：{}", abs, e.getMessage());
            response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
        }
    }

    /**
     * 清空 SVN 目录和压缩包条目的缓存。
     * @return 缓存清理成功响应
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @PostMapping("/cache/clear")
    public AjaxResult clearCache()
    {
        resourceService.clearCaches();
        return AjaxResult.success();
    }

    /**
     * 将绝对地址或仓库相对路径解析为允许访问的 SVN 地址。
     * @param url 待访问的 SVN 地址或仓库相对路径
     * @return 规范化的绝对地址，功能停用或地址无效时为 null
     */
    private String resolveAndCheck(String url)
    {
        if (!props.isEnabled()) {
            return null;
        }
        String abs = guard.normalize(url);
        if (abs == null && url != null && !url.isEmpty() && !url.startsWith("http"))
        {
            String base = props.getBaseUrl();
            if (base == null || base.isEmpty())
            {
                return null;
            }
            String b = base.endsWith("/") ? base : base + "/";
            String rest = url.startsWith("/") ? url.substring(1) : url;
            abs = guard.normalize(b + rest);
        }
        if (abs == null)
        {
            return null;
        }
        return guard.rejectReason(abs) == null ? abs : null;
    }

    /**
     * 提取 SVN 地址末段并尝试按 UTF-8 解码。
     * @param url SVN 地址
     * @return 解码后的末段，解码失败时为原始末段
     */
    private static String lastSegment(String url)
    {
        String p = url;
        int q = p.indexOf('?');
        if (q >= 0)
        {
            p = p.substring(0, q);
        }
        if (p.endsWith("/"))
        {
            p = p.substring(0, p.length() - 1);
        }
        int i = p.lastIndexOf('/');
        String name = i >= 0 ? p.substring(i + 1) : p;
        try
        {
            return java.net.URLDecoder.decode(name, StandardCharsets.UTF_8.name());
        }
        catch (Exception e)
        {
            return name;
        }
    }

    /**
     * 提取文件名的小写扩展名。
     * @param name 文件名称
     * @return 小写扩展名，无扩展名时为空字符串
     */
    private static String extOf(String name)
    {
        int i = name.lastIndexOf('.');
        return i < 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase();
    }

    /**
     * 根据扩展名选择文件响应的媒体类型。
     * @param ext 小写文件扩展名
     * @return 匹配的媒体类型，未知扩展名使用二进制流类型
     */
    private static String contentTypeOf(String ext)
    {
        switch (ext)
        {
            case "pdf":
                return "application/pdf";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "txt":
            case "log":
            case "csv":
                return "text/plain; charset=UTF-8";
            default:
                return "application/octet-stream";
        }
    }
}
