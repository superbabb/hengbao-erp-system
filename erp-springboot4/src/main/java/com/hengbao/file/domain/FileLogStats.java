package com.hengbao.file.domain;

import lombok.Data;

/**
 * 承载文件操作日志的上传次数、下载次数和操作总数。
 * @author pigzhu
 */
@Data
public class FileLogStats {
    private Long uploadCount;
    private Long downloadCount;
    private Long total;
}
