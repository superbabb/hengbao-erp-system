package com.ruoyi.file.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletResponse;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.config.SvnProperties;
import com.ruoyi.file.domain.vo.SvnArchiveEntryVo;
import com.ruoyi.file.domain.vo.SvnEntryVo;
import com.ruoyi.file.service.svn.SvnClient;
import com.ruoyi.file.service.svn.SvnPathGuard;
import com.ruoyi.file.service.svn.SvnRemarkParser;
import com.ruoyi.file.service.svn.SvnResourceService;
import com.ruoyi.file.service.svn.SvnUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * SVN 资源代理。
 * <p>
 * 前端只与本系统交互，凭据不出后端。所有入口先过 {@link SvnPathGuard} 白名单。
 */
@RestController
@RequestMapping("/system/file/svn")
public class SvnResourceController extends BaseController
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

    /** 连通性自检 */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/ping")
    public AjaxResult ping()
    {
        Map<String, Object> m = new HashMap<>();
        int status = props.isEnabled() ? svnClient.pingStatus() : -1;
        m.put("enabled", props.isEnabled());
        m.put("baseUrl", props.getBaseUrl());
        m.put("reachable", props.isEnabled() && status == 0);
        m.put("authFailed", status == 401 || status == 403);
        m.put("reason", status == 0 ? "ok" : (status == -1 ? "network" : "http " + status));
        m.put("dirCache", resourceService.dirCacheSize());
        m.put("archiveCache", resourceService.archiveCacheSize());
        return AjaxResult.success(m);
    }

    /**
     * 从备注里抽出 SVN 地址。
     * <p>
     * 前端「资源 N」按钮的数据来源。
     */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @GetMapping("/remark")
    public AjaxResult remark(String remark)
    {
        List<String> urls = remarkParser.extract(remark);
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

    /** 列目录 */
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
        catch (SvnUnavailableException e)
        {
            return unavailable(abs, e);
        }
        catch (Exception e)
        {
            return AjaxResult.error("列目录失败：" + e.getMessage());
        }
    }

    /** 读取压缩包清单 */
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
        catch (SvnUnavailableException e)
        {
            return unavailable(abs, e);
        }
        catch (Exception e)
        {
            return AjaxResult.error("读取压缩包失败：" + e.getMessage());
        }
    }

    /**
     * 文本预览。
     * <p>
     * 只对纯文本类开放；Office / PDF 走下载，不在页面内渲染。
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
        catch (SvnUnavailableException e)
        {
            return unavailable(abs, e);
        }
        catch (Exception e)
        {
            return AjaxResult.error("读取失败：" + e.getMessage());
        }
    }

    /**
     * 服务器侧不可达。
     * <p>
     * 不返回错误码，否则前端会弹一条红字；改为正常返回并带 unavailable 标记，
     * 由抽屉提示改用浏览器直连。
     */
    private AjaxResult unavailable(String abs, SvnUnavailableException e)
    {
        Map<String, Object> m = new HashMap<>();
        m.put("url", abs);
        m.put("path", guard.toRepoPath(abs));
        m.put("entries", new java.util.ArrayList<>());
        m.put("unavailable", true);
        m.put("message", e.getMessage());
        return AjaxResult.success(m);
    }

    /**
     * 下载 / 内联查看。
     *
     * @param inline 1 = 浏览器内联（pdf、图片预览用），其余为附件下载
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
        catch (SvnUnavailableException e)
        {
            log.warn("[SVN] 下载不可达 {}：{}", abs, e.getMessage());
            writeJsonError(response, e.getMessage());
        }
        catch (IOException e)
        {
            log.warn("[SVN] 下载失败 {}：{}", abs, e.getMessage());
            writeJsonError(response, "SVN 读取失败：" + e.getMessage());
        }
    }

    /**
     * 下载失败时回写 JSON。
     * <p>
     * 前端对 blob 响应会先看 Content-Type，识别为 JSON 就当成错误文案处理，
     * 不会把错误内容存成损坏的文件。
     */
    private void writeJsonError(HttpServletResponse response, String msg)
    {
        if (response.isCommitted())
        {
            return;
        }
        try
        {
            response.reset();
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("application/json;charset=utf-8");
            String safe = msg == null ? "" : msg.replace("\\", "\\\\").replace("\"", "\\\"");
            response.getWriter().write("{\"code\":500,\"msg\":\"" + safe + "\"}");
            response.getWriter().flush();
        }
        catch (IOException ignore)
        {
            // 响应已不可写，无能为力
        }
    }

    /** 清缓存，便于运维手动刷新 */
    @PreAuthorize("@ss.hasPermi('system:file:svn:view')")
    @PostMapping("/cache/clear")
    public AjaxResult clearCache()
    {
        resourceService.clearCaches();
        return AjaxResult.success();
    }

    /**
     * 规整地址并做白名单校验。
     *
     * @return 合法时返回绝对地址，否则 null
     */
    private String resolveAndCheck(String url)
    {
        String abs = guard.normalize(url);
        if (abs == null && url != null && !url.isEmpty() && !url.startsWith("http"))
        {
            // 相对仓库根的路径（ind/branches/...）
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

    private static String extOf(String name)
    {
        int i = name.lastIndexOf('.');
        return i < 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase();
    }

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
