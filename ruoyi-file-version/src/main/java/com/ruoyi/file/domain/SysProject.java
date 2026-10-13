package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

/**
 * 项目实体 sys_project
 * <p>
 * C-b（2026-10-13）：系统线「按项目派发」的落点。
 * <p>
 * 名称**允许重名**（历史数据证明重名是常态）——
 * 所以 {@code project_id} 才是稳定标识，{@code project_name} 仅供展示与检索，
 * 且**不能**做唯一键，也不能拿来做关联（改名会漂移、重名无法区分）。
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
