package com.hengbao.file.service.svn;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.github.junrar.Archive;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;
import com.hengbao.file.domain.vo.SvnArchiveEntryVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 从 SVN 压缩包临时文件读取 ZIP 或 RAR 条目元数据。
 * @author pigzhu
 */
@Slf4j
@Component
public class SvnArchiveService
{
    private static final int EOCD_SIG = 0x06054b50;
    private static final int EOCD_MIN_BYTES = 22;
    private static final int EOCD_MAX_BYTES = EOCD_MIN_BYTES + 65535;
    private static final int CEN_SIG = 0x02014b50;
    private static final int CEN_MIN_BYTES = 46;
    private static final int FLAG_UTF8 = 0x0800;
    private static final Charset GBK = Charset.forName("GBK");

    /**
     * 根据压缩包文件名选择 ZIP 或 RAR 解析。
     * @param fileName 压缩包的原始文件名
     * @param path 已下载的压缩包临时文件
     * @return 包内文件及目录条目
     * @throws IOException 格式不支持或压缩包读取失败
     */
    public List<SvnArchiveEntryVo> list(String fileName, Path path) throws IOException
    {
        String lower = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".zip"))
        {
            return listZip(path);
        }
        if (lower.endsWith(".rar"))
        {
            return listRar(path);
        }
        throw new IOException("不是受支持的压缩包：" + fileName);
    }

    /**
     * 读取 ZIP 中央目录中的名称、目录标记和解压后大小。
     * @param path ZIP 临时文件
     * @return ZIP 条目列表
     * @throws IOException ZIP 打开或解析失败
     */
    private List<SvnArchiveEntryVo> listZip(Path path) throws IOException
    {
        List<SvnArchiveEntryVo> entries = new ArrayList<>();
        try (ZipFile zip = new ZipFile(path.toFile(), zipCharset(path)))
        {
            var items = zip.entries();
            while (items.hasMoreElements())
            {
                ZipEntry item = items.nextElement();
                SvnArchiveEntryVo row = new SvnArchiveEntryVo();
                row.setName(item.getName());
                row.setDirectory(item.isDirectory());
                row.setSize(item.getSize());
                entries.add(row);
            }
        }
        return entries;
    }

    /**
     * 读取 RAR 中各条目的名称、目录标记和解压后大小。
     * @param path RAR 临时文件
     * @return RAR 条目列表
     * @throws IOException 压缩包加密、格式无效或文件读取失败
     */
    private List<SvnArchiveEntryVo> listRar(Path path) throws IOException
    {
        List<SvnArchiveEntryVo> entries = new ArrayList<>();
        try (Archive archive = new Archive(path.toFile()))
        {
            if (archive.isEncrypted())
            {
                throw new IOException("压缩包已加密，无法列出内容");
            }
            for (FileHeader header : archive.getFileHeaders())
            {
                String name;
                try
                {
                    name = header.getFileName();
                }
                catch (Exception _)
                {
                    name = "(文件名无法解析)";
                }
                SvnArchiveEntryVo row = new SvnArchiveEntryVo();
                row.setName(name);
                row.setDirectory(header.isDirectory());
                row.setSize(header.getFullUnpackSize());
                entries.add(row);
            }
        }
        catch (RarException e)
        {
            throw new IOException("压缩包解析失败：" + e.getMessage(), e);
        }
        return entries;
    }

    /**
     * 根据 ZIP 中央目录首条记录的编码标志选择文件名字符集。
     * @param path ZIP 临时文件
     * @return 标记 UTF-8 时返回 UTF-8，其余情况返回 GBK
     */
    private static Charset zipCharset(Path path)
    {
        try (RandomAccessFile zip = new RandomAccessFile(path.toFile(), "r"))
        {
            long size = zip.length();
            int tailSize = (int) Math.min(size, EOCD_MAX_BYTES);
            ByteBuffer tail = ByteBuffer.allocate(tailSize).order(ByteOrder.LITTLE_ENDIAN);
            zip.seek(size - tailSize);
            zip.readFully(tail.array());
            for (int pos = tailSize - EOCD_MIN_BYTES; pos >= 0; pos--)
            {
                if (tail.getInt(pos) != EOCD_SIG)
                {
                    continue;
                }
                long directoryOffset = Integer.toUnsignedLong(tail.getInt(pos + 16));
                if (directoryOffset <= size - CEN_MIN_BYTES)
                {
                    zip.seek(directoryOffset);
                    if (Integer.reverseBytes(zip.readInt()) == CEN_SIG)
                    {
                        zip.skipBytes(4);
                        return (Short.reverseBytes(zip.readShort()) & FLAG_UTF8) != 0
                                ? StandardCharsets.UTF_8 : GBK;
                    }
                }
                break;
            }
        }
        catch (IOException e)
        {
            log.debug("[SVN] ZIP 编码标志位解析失败，按 GBK 处理：{}", e.getMessage());
        }
        return GBK;
    }
}
