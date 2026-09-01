package com.ruoyi.file.domain.vo;

import lombok.Data;

@Data
public class FileOperLogStatsVo {

    private Long uploadCount;

    private Long downloadCount;

    private Long total;
}