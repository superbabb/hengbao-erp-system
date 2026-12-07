package com.hengbao.file.domain.vo;

import java.util.Date;

import lombok.Data;

/**
 * 表示 SVN 目录下的文件或子目录，包含仓库路径、大小和修改时间。
 * @author pigzhu
 */
@Data
public class SvnEntryVo
{
        private String path;

        private String name;

        private boolean directory;

        private long size;

        private Date lastModified;

        private String ext;
}
