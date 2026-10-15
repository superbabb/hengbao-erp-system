package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 项目实体 sys_project。
 * <p>
 * projectName 允许重名，仅供展示与检索；稳定标识是 {@code project_id}。
 *
 * @author ruoyi
 */
@Data
public class SysProject extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 项目ID（应用层生成，全局唯一） */
    private String projectId;

    /** 项目名称（允许重名，不设唯一约束） */
    private String projectName;

    /** 删除标志（0 存在 1 删除） */
    private String delFlag;
}
