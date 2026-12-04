package com.ruoyi.file.service.svn;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.github.junrar.Archive;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;
import com.ruoyi.file.domain.vo.SvnArchiveEntryVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 读取压缩包内的文件清单。
 * <p>
 * 只读中央目录，不解压内容。压缩包里常是 exe/dll，解出来也没有意义。
 * <p>
 * 编码：老包一律 GBK。ZIP 规范靠通用标志位 bit 11 区分是否 UTF-8，
 * 所以先读标志位再决定用哪个 charset，两头都不会错。
 */
@Slf4j
@Component
public class SvnArchiveService
{
    private static final int EOCD_SIG = 0x06054b50;

    private static final int CEN_SIG = 0x02014b50;

    /** 通用标志位 bit 11：文件名是 UTF-8 */
    private static final int FLAG_UTF8 = 0x0800;

    private static final Charset GBK = Charset.forName("GBK");

    /**
     * 列出压缩包内容。
     *
     * @param fileName 文件名，用于判定格式
     * @param data     压缩包字节
     * @return 条目清单；不是受支持的压缩包时抛异常
     */
    public List<SvnArchiveEntryVo> list(String fileName, byte[] data) throws IOException
    {
        String lower = fileName == null ? "" : fileName.toLowerCase();
        if (lower.endsWith(".zip"))
        {
            return listZip(data);
        }
        if (lower.endsWith(".rar"))
        {
            return listRar(data);
        }
        throw new IOException("不是受支持的压缩包：" + fileName);
    }

    private List<SvnArchiveEntryVo> listZip(byte[] data) throws IOException
    {
        List<SvnArchiveEntryVo> out = new ArrayList<>();
        Charset cs = zipCharset(data);
        File tmp = Files.createTempFile("svn-zip-", ".zip").toFile();
        try
        {
            Files.copy(new ByteArrayInputStream(data), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            try (ZipFile zf = new ZipFile(tmp, cs))
            {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements())
                {
                    ZipEntry e = en.nextElement();
                    SvnArchiveEntryVo vo = new SvnArchiveEntryVo();
                    vo.setName(e.getName());
                    vo.setDirectory(e.isDirectory());
                    vo.setSize(e.getSize());
                    out.add(vo);
                }
            }
        }
        finally
        {
            deleteQuietly(tmp);
        }
        return out;
    }

    private List<SvnArchiveEntryVo> listRar(byte[] data) throws IOException
    {
        List<SvnArchiveEntryVo> out = new ArrayList<>();
        File tmp = Files.createTempFile("svn-rar-", ".rar").toFile();
        try
        {
            Files.copy(new ByteArrayInputStream(data), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            // junrar 用平台默认编码解非 ASCII 名；服务器是中文 Windows，即 GBK
            Archive ar = new Archive(tmp);
            try
            {
                if (ar.isEncrypted())
                {
                    throw new IOException("压缩包已加密，无法列出内容");
                }
                for (FileHeader h : ar.getFileHeaders())
                {
                    SvnArchiveEntryVo vo = new SvnArchiveEntryVo();
                    String name;
                    try
                    {
                        name = h.getFileName();
                    }
                    catch (Exception e)
                    {
                        name = "(文件名无法解析)";
                    }
                    vo.setName(name);
                    vo.setDirectory(h.isDirectory());
                    vo.setSize(h.getFullUnpackSize());
                    out.add(vo);
                }
            }
            finally
            {
                ar.close();
            }
        } catch (RarException e) {
            throw new IOException("压缩包解析失败：" + e.getMessage(), e);
        } finally
        {
            deleteQuietly(tmp);
        }
        return out;
    }

    private static void deleteQuietly(File f)
    {
        if (f != null && !f.delete())
        {
            f.deleteOnExit();
        }
    }

    /**
     * 判断 ZIP 文件名编码。
     * <p>
     * 解析 End Of Central Directory 定位中央目录，读第一个条目的通用标志位。
     * 解析失败时回落 GBK —— 与实际数据一致（老包都是 GBK）。
     */
    static Charset zipCharset(byte[] data)
    {
        try
        {
            int eocd = findEocd(data);
            if (eocd < 0)
            {
                return GBK;
            }
            // EOCD 结构：sig(4) disk(2) cdDisk(2) nDisk(2) nTotal(2) cdSize(4) cdOffset(4) commentLen(2)
            long cdOffset = readUInt32LE(data, eocd + 16);
            int pos = (int) cdOffset;
            if (pos < 0 || pos + 46 > data.length)
            {
                return GBK;
            }
            if (readUInt32LE(data, pos) != CEN_SIG)
            {
                return GBK;
            }
            // 中央目录条目：sig(4) ... flags 在偏移 8（2 字节）
            int flags = readUInt16LE(data, pos + 8);
            return (flags & FLAG_UTF8) != 0 ? StandardCharsets.UTF_8 : GBK;
        }
        catch (Exception e)
        {
            log.debug("[SVN] ZIP 编码标志位解析失败，按 GBK 处理：{}", e.getMessage());
            return GBK;
        }
    }

    /** 从尾部向前找 EOCD 签名，容忍最多 64KB 注释 */
    private static int findEocd(byte[] data)
    {
        int minPos = Math.max(0, data.length - 65557);
        for (int i = data.length - 22; i >= minPos; i--)
        {
            if (readUInt32LE(data, i) == EOCD_SIG)
            {
                return i;
            }
        }
        return -1;
    }

    private static long readUInt32LE(byte[] b, int off)
    {
        if (off < 0 || off + 4 > b.length)
        {
            return -1;
        }
        return (b[off] & 0xFFL)
                | ((b[off + 1] & 0xFFL) << 8)
                | ((b[off + 2] & 0xFFL) << 16)
                | ((b[off + 3] & 0xFFL) << 24);
    }

    private static int readUInt16LE(byte[] b, int off)
    {
        if (off < 0 || off + 2 > b.length)
        {
            return 0;
        }
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }
}
