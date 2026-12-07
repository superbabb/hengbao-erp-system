package com.hengbao.file.service.svn;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Semaphore;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.file.config.SvnProperties;
import com.hengbao.file.domain.vo.SvnArchiveEntryVo;
import com.hengbao.file.domain.vo.SvnEntryVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 编排 SVN 目录、压缩包和文件读取，并缓存目录与压缩包条目。
 * @author pigzhu
 */
@Slf4j
@Service
public class SvnResourceService
{
    private static final int DIR_CACHE_SIZE = 512;

    private static final int ARCHIVE_CACHE_SIZE = 64;

    private static final long ARCHIVE_MAX_BYTES = 200L * 1024 * 1024;

    private static final int ARCHIVE_MAX_CONCURRENT = 2;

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

    private final Semaphore archiveSlots = new Semaphore(ARCHIVE_MAX_CONCURRENT);

    /**
     * 优先使用有效缓存，按需读取并缓存 SVN 目录条目。
     * @param absUrl 经校验的 SVN 目录绝对地址
     * @return 目录内文件和子目录条目
     * @throws IOException 目录读取失败
     */
    public List<SvnEntryVo> list(String absUrl) throws IOException
    {
        long ttl = props.getDirCacheSeconds() * 1000L;
        List<SvnEntryVo> cached = dirCache.get(absUrl, ttl, () -> {
            try
            {
                return client.list(absUrl);
            }
            catch (IOException e)
            {
                log.warn("[SVN] 列目录失败 {}：{}", absUrl, e.getMessage());
                return null;
            }
        });
        if (cached == null)
        {
            throw new IOException("目录读取失败或不可达");
        }
        return cached;
    }

    /**
     * 读取并缓存 SVN 压缩包内的条目元数据。
     * @param absUrl 经校验的压缩包绝对地址
     * @param fileName 用于识别格式的压缩包文件名
     * @return 压缩包内的文件和目录条目
     * @throws IOException 压缩包读取、解析失败或超出大小上限
     * @throws ServiceException 压缩包预览达到并发上限
     */
    public List<SvnArchiveEntryVo> archiveEntries(String absUrl, String fileName) throws IOException
    {
        long ttl = props.getArchiveCacheSeconds() * 1000L;
        List<SvnArchiveEntryVo> cached = archiveCache.get(absUrl, ttl, () -> loadArchive(absUrl, fileName));
        if (cached == null)
        {
            throw new IOException("压缩包读取失败或超出大小上限");
        }
        return cached;
    }

    /**
     * 按预览并发和文件大小上限下载压缩包并解析条目。
     * @param absUrl 经校验的压缩包绝对地址
     * @param fileName 原始压缩包文件名
     * @return 压缩包条目，读取失败时为 null
     * @throws ServiceException 压缩包预览达到并发上限
     */
    private List<SvnArchiveEntryVo> loadArchive(String absUrl, String fileName)
    {
        if (!archiveSlots.tryAcquire())
        {
            throw new ServiceException("压缩包预览繁忙，请稍后重试");
        }
        try
        {
            String suffix = fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".rar") ? ".rar" : ".zip";
            Path tempFile = Files.createTempFile("svn-archive-", suffix);
            try
            {
                try (OutputStream out = Files.newOutputStream(tempFile))
                {
                    client.copyTo(absUrl, out, ARCHIVE_MAX_BYTES);
                }
                return archiveService.list(fileName, tempFile);
            }
            finally
            {
                deletePreviewFile(tempFile);
            }
        }
        catch (IOException e)
        {
            log.warn("[SVN] 读压缩包清单失败 {}：{}", absUrl, e.getMessage());
            return null;
        }
        finally
        {
            archiveSlots.release();
        }
    }

    /**
     * 清理预览临时文件，删除失败时登记退出清理。
     * @param tempFile 待删除的临时文件
     */
    private static void deletePreviewFile(Path tempFile)
    {
        try
        {
            Files.deleteIfExists(tempFile);
        }
        catch (IOException e)
        {
            log.warn("[SVN] 清理压缩包临时文件失败：{}", e.getMessage());
            tempFile.toFile().deleteOnExit();
        }
    }

    /**
     * 打开 SVN 文件下载流。
     * @param absUrl 经校验的 SVN 文件绝对地址
     * @return 带文件流的 HTTP 响应，调用方负责关闭
     * @throws IOException 文件打开失败
     */
    public okhttp3.Response open(String absUrl) throws IOException
    {
        return client.openStream(absUrl);
    }

    /**
     * 按预览上限读取文本，优先使用 GBK 并按需尝试 UTF-8。
     * @param absUrl 经校验的文本文件绝对地址
     * @return 解码后的文本内容
     * @throws IOException 文件读取失败或超出预览大小上限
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

    /**
     * 清除目录条目与压缩包条目缓存。
     */
    public void clearCaches()
    {
        dirCache.clear();
        archiveCache.clear();
    }

    /**
     * 统计当前缓存的 SVN 目录条数。
     * @return 目录缓存中保留的条目数
     */
    public int dirCacheSize()
    {
        return dirCache.size();
    }

    /**
     * 统计当前缓存的 SVN 压缩包条数。
     * @return 压缩包缓存中保留的条目数
     */
    public int archiveCacheSize()
    {
        return archiveCache.size();
    }
}
