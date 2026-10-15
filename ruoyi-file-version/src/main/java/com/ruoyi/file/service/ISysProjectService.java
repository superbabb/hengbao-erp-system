package com.ruoyi.file.service;

import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;

import java.util.List;

/**
 * 项目 Service
 *
 * @author ruoyi
 */
public interface ISysProjectService
{
    /**
     * 模糊检索已有项目（派发页面下拉用）。
     *
     * @param keyword 名称片段；为空则返回最近建立的项目
     * @return 带旁证的候选列表
     */
    List<SysProjectVo> search(String keyword);

    /**
     * 项目列表（系统管理 → 项目管理页面）。
     * <p>
     * 分页由调用方（Controller 的 {@code startPage()}）接管。
     * 每项带需求表数、任务数与派生项目状态。
     *
     * @param query 查询条件（{@code projectName} 模糊匹配）
     * @return 项目列表
     */
    List<SysProjectVo> list(SysProject query);

    /**
     * 项目下的需求表清单（含状态、含「是否已派到本组」标记）。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, auditStatus, dispatched}}
     */
    List<java.util.Map<String, Object>> filesOf(String projectId, String groupCode);

    /**
     * 项目状态聚合：项目状态由需求表派生，不存状态列。
     * <p>
     * 口径：全部 60 → {@code '60'}；最落后（NULL 按 {@code '40'}）已在 50/60 → {@code '50'}；
     * 否则取最落后的原状态。
     * <p>
     * {@code projectStatus} 可能缺键（值为 null 时 MyBatis 不写入 Map）。
     *
     * @param projectId 项目ID
     * @return {@code {fileCount, doneCount, unknownCount, projectStatus?}}；
     *         {@code projectId} 为空时返回 {@code null}
     */
    java.util.Map<String, Object> statusOf(String projectId);

    /**
     * 解析派发时提交的项目。
     * <p>
     * 语义由「添加新项目」复选框（{@code createNew}）决定：{@code true} 时建档新项目
     * （名称必需，ID 由后端生成，忽略 {@code projectId}）；{@code false} 时只归入已有项目，
     * {@code projectId} 无效则返回 {@code null}，不凭名称新建。
     *
     * @param projectId   选中的已有项目 ID，可为空
     * @param projectName 项目名称，可为空
     * @param createNew   是否建档新项目（即「添加新项目」被勾选）
     * @return 生效的项目；未指定 / 归入失败时返回 null
     */
    SysProject resolveOrCreate(String projectId, String projectName, boolean createNew);
}
