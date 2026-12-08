package com.ruoyi.file.service.svn;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.ruoyi.file.config.SvnProperties;
import com.ruoyi.file.domain.vo.SvnArchiveEntryVo;
import com.ruoyi.file.domain.vo.SvnEntryVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * SVN 资源访问的业务层：目录列表、压缩包清单带缓存，下载与预览走流。
 */
@Slf4j
@Service
public class SvnResourceService
{
    /** 目录缓存上限 */
    private static final int DIR_CACHE_SIZE = 512;

    /** 压缩包清单缓存上限 */
    private static final int ARCHIVE_CACHE_SIZE = 64;

    /** 读压缩包清单的大小上限：超过就不解析，避免拖垮内存 */
    private static final long ARCHIVE_MAX_BYTES = 200L * 1024 * 1024;

    /** 文本预览上限 */
    public static final long TEXT_PREVIEW_MAX_BYTES = 512L * 1024;

    @Autowired
    private SvnProperties props;

    @Autowired
    private SvnClient client;

    @Autowired
    private SvnArchiveService archiveService;

    private final TtlLruCache<String, List<SvnEntryVo>> dirCache =
            new TtlLruCache<>(DIR_CACHE_SIZE);

    private final TtlLruCache<String, List<SvnArchiveEntryVo>> archiveCache =
            new TtlLruCache<>(ARCHIVE_CACHE_SIZE);

    /**
     * 列目录；结果按 svn.dir-cache-seconds 缓存。
     *
     * @param absUrl 已过白名单的绝对地址
     */
    public List<SvnEntryVo> list(String absUrl) throws IOException
    {
        long ttl = props.getDirCacheSeconds() * 1000L;
        // 缓存用 null 表示失败，异常本身要另存才能把原因带出去
        final IOException[] failure = new IOException[1];
        List<SvnEntryVo> cached = dirCache.get(absUrl, ttl, () -> {
            try
            {
                return client.list(absUrl);
            }
            catch (IOException e)
            {
                log.warn("[SVN] 列目录失败 {}：{}", absUrl, e.getMessage());
                failure[0] = e;
                return null;
            }
        });
        if (cached == null)
        {
            throw failure[0] != null ? failure[0] : new IOException("目录读取失败或不可达");
        }
        return cached;
    }

    /**
     * 压缩包清单；按 svn.archive-cache-seconds 缓存。
     *
     * @param absUrl   已过白名单的绝对地址
     * @param fileName 文件名，判断 zip / rar
     */
    public List<SvnArchiveEntryVo> archiveEntries(String absUrl, String fileName) throws IOException
    {
        String key = absUrl;
        long ttl = props.getArchiveCacheSeconds() * 1000L;
        final IOException[] failure = new IOException[1];
        List<SvnArchiveEntryVo> cached = archiveCache.get(key, ttl, () -> {
            try
            {
                byte[] data = client.readBytes(absUrl, ARCHIVE_MAX_BYTES);
                return archiveService.list(fileName, data);
            }
            catch (IOException e)
            {
                log.warn("[SVN] 读压缩包清单失败 {}：{}", absUrl, e.getMessage());
                failure[0] = e;
                return null;
            }
        });
        if (cached == null)
        {
            throw failure[0] != null ? failure[0] : new IOException("压缩包读取失败或超出大小上限");
        }
        return cached;
    }

    /** 取文件响应；调用方负责关闭（含 body 流） */
    public okhttp3.Response open(String absUrl) throws IOException
    {
        return client.openStream(absUrl);
    }

    /**
     * 读文本预览。
     * <p>
     * 老文件多为 GBK，先按 GBK 解；解出替换字符过多时改按 UTF-8 重读。
     */
    public String readText(String absUrl) throws IOException
    {
        byte[] data = client.readBytes(absUrl, TEXT_PREVIEW_MAX_BYTES);
        String gbk = new String(data, Charset.forName("GBK"));
        if (gbk.indexOf('\uFFFD') >= 0)
        {
            String utf8 = new String(data, StandardCharsets.UTF_8);
            if (utf8.indexOf('\uFFFD') < 0)
            {
                return utf8;
            }
        }
        return gbk;
    }

    /** 清缓存，便于运维手动刷新 */
    public void clearCaches()
    {
        dirCache.clear();
        archiveCache.clear();
    }

    public int dirCacheSize()
    {
        return dirCache.size();
    }

    public int archiveCacheSize()
    {
        return archiveCache.size();
    }
}
