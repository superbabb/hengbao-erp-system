package com.ruoyi.file.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 需求归档入参。
 * <p>
 * 2026-09-17 新增：归档从「可选填路径」变成**必须落实归属与路径**，
 * 同时要能表达「并入某个已有需求作为新版本」，参数从 3 个涨到 6 个，
 * 再堆在方法签名上就没有可读性了，遂收成一个入参对象。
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
     * 新需求归档时**必填**；并入已有需求时可选 —— 那种情况下路径继承目标需求，
     * 审核不必重复指定。
     */
    private String targetPath;

    /**
     * 项目名称。归档时**必填**。
     * <p>
     * 上传阶段不填（提交人只填文件名），由审核在此补齐。
     * 并入已有需求时忽略本字段（沿用目标需求的项目名）。
     */
    private String projectName;

    /**
     * 业务类型标签（字典 {@code sys_business_type} 的键）。归档时**必填**，至少一项。
     * <p>
     * 并入已有需求时忽略（沿用目标需求的标签）。
     */
    private List<String> tags;

    /**
     * 并入的目标需求ID（可选）。
     * <p>
     * 非空即「方案 A」：把本次归档的文件**并入**该需求，作为它的一个新版本，
     * 而不是生成一条新的需求编号。用于审核判定
     * 「这个文件其实是某张已有需求表的新版本」。
     */
    private String mergeIntoFileId;
}
