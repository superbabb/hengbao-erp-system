package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 需求归档入参。
 *
 * @author ruoyi
 */
@Data
public class ReqArchiveDTO
{
    /** 要归档的需求ID */
    private String fileId;

    /** 归档备注 */
    private String remark;

    /**
     * 目标目录（逻辑路径，如 {@code /项目A/子目录/}）。
     * <p>
     * 新需求归档时必填；并入已有需求时可选，路径继承目标需求。
     */
    private String targetPath;

    /**
     * 项目名称。归档时必填，由审核补齐；并入已有需求时忽略（沿用目标需求的项目名）。
     */
    private String projectName;

    /**
     * 业务类型标签（字典 {@code sys_business_type} 的键）。归档时必填，至少一项；并入已有需求时忽略。
     */
    private List<String> tags;

    /**
     * 并入的目标需求ID（可选）：非空时把本次归档的文件并入该需求，作为它的一个新版本。
     */
    private String mergeIntoFileId;

    /**
     * 是否把归档后的文件标注为新文件（无旧版需求表）。
     * 仅对 xls/xlsx 生效，并入已有需求时忽略。
     */
    private Boolean markNewFile;
}
