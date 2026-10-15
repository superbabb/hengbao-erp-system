package com.ruoyi.file.service;

import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;

import java.util.List;

/**
 * 项目 Service（C-b / 2026-10-13）
 *
 * @author ruoyi
 */
public interface ISysProjectService
{
    /**
     * 模糊检索已有项目（派发页面下拉用）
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
     * <p>
     * 阶段 5（2026-10-15）启用 —— 任务列表展开行展示「本项目下的需求表 + 各自状态」。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, auditStatus, dispatched}}
     */
    List<java.util.Map<String, Object>> filesOf(String projectId, String groupCode);

    /**
     * 项目状态聚合（阶段 4 / 2026-10-15）。
     * <p>
     * 项目状态由需求表**派生**，不存状态列。
     * <p>
     * 口径：全部 60 → {@code '60'}；最落后（NULL 按仓库约定当 40）
     * 已在 50/60 → {@code '50'}；否则取最落后的原状态。
     * <p>
     * 返回 {@code {fileCount, doneCount, unknownCount, projectStatus?}}。
     * <b>{@code projectStatus} 可能缺键</b>（值为 null 时 MyBatis 不写入 Map）。
     *
     * @param projectId 项目ID
     * @return 聚合结果；{@code projectId} 为空时返回 {@code null}
     */
    java.util.Map<String, Object> statusOf(String projectId);

    /**
     * 解析派发时提交的项目。
     * <p>
     * 语义由**「添加新项目」复选框**（{@code createNew}）决定：
     * <ul>
     *   <li>{@code createNew = true} → **建档新项目**（名称必需，ID 由后端生成）；
     *       此时忽略 {@code projectId}</li>
     *   <li>{@code createNew = false} → **只能归入已有项目**：
     *       {@code projectId} 有效则归入；为空或查不到 → 返回 {@code null}，
     *       **不会凭名称新建**</li>
     * </ul>
     * <p>
     * 为何不再用「有无 projectId」推断该不该新建（旧口径，2026-10-15 废）：
     * 那样「未勾选新建、又自己敲了一个新名字」会静默建档一个项目，
     * 而用户并没有表达要新建 —— 复选框存在的意义就是让意图明确。
     *
     * @param projectId   选中的已有项目 ID，可为空
     * @param projectName 项目名称，可为空
     * @param createNew   是否**建档新项目**（即「添加新项目」被勾选）
     * @return 生效的项目；未指定 / 归入失败时返回 null
     */
    SysProject resolveOrCreate(String projectId, String projectName, boolean createNew);
}
