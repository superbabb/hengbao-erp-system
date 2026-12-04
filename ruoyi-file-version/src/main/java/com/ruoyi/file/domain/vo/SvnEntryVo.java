package com.ruoyi.file.domain.vo;

import java.util.Date;

import lombok.Data;

/**
 * SVN 仓库里的一个条目（目录或文件）。
 */
@Data
public class SvnEntryVo
{
    /** 相对仓库根的路径，如 branches/UICS2021/.../x.zip */
    private String path;

    /** 文件名（已解码） */
    private String name;

    /** 是否目录 */
    private boolean directory;

    /** 字节数；目录为 0 */
    private long size;

    /** 最后修改时间 */
    private Date lastModified;

    /** 扩展名（小写，不含点）；目录为空 */
    private String ext;
}
