package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 项目 Mapper
 *
 * @author ruoyi
 */
public interface SysProjectMapper
{
    /**
     * 按主键查（只查未删除）
     *
     * @param projectId 项目ID
     * @return 项目；不存在返回 null
     */
    SysProject selectSysProjectById(@Param("projectId") String projectId);

    /**
     * 模糊检索候选（带旁证统计），供派发页面下拉用
     *
     * @param keyword 名称片段；为空则返回最近的若干条
     * @return 候选列表
     */
    List<SysProjectVo> searchCandidates(@Param("keyword") String keyword);

    /**
     * 项目下的需求表清单（含状态、含「是否已派到本组」标记）。
     * <p>
     * 阶段 5（2026-10-15）启用：任务列表的展开行用它展示
     * 「本项目下的需求表 + 各自状态」——「通过项目倒查需求」的落点。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, auditStatus, dispatched}}
     */
    java.util.List<java.util.Map<String, Object>> selectProjectFiles(@Param("projectId") String projectId,
                                                                    @Param("groupCode") String groupCode);

    /**
     * 项目状态聚合（阶段 4 / 2026-10-15）。
     * <p>
     * **不新增状态列** —— 项目状态永远是**派生**的，不存状态列。
     * <p>
     * 口径：
     * <ul>
     *   <li>{@code projectStatus}：全部 60 → {@code '60'}；
     *       否则取**最落后**那张的状态（{@code min}）；
     *       但若最落后的已在 50/60（都开工了）→ 统一报 {@code '50'}。</li>
     *   <li>{@code fileCount}：项目下的需求表数（不含目录、不含已删）</li>
     *   <li>{@code doneCount}：其中已完成（{@code '60'}）的数</li>
     *   <li>{@code unknownCount}：其中 {@code audit_status} 为 NULL 的数</li>
     * </ul>
     * <p>
     * <b>状态为 NULL 的行按 {@code '40'}（已归档）参与比较</b> ——
     * {@code min()} 会忽略 NULL，不兜底的话会得到**过于乐观**的结果
     * （例：{@code {NULL,'60'}} → {@code '50'} 即「开发中」，而实际有张表连状态都没有）。
     * 兜底值与本项目 {@code FileReqFlowServiceImpl.normalizeStatus} 的约定一致。
     * <p>
     * <b>注意 {@code projectStatus} 可能缺键</b>：MyBatis 默认
     * {@code callSettersOnNulls=false}，值为 null 的列**不会写进 Map**。
     * 无表 / 全部行状态异常时该键不存在。调用方取值请用 {@code ?? null} 之类的写法。
     *
     * @param projectId 项目ID
     * @return {@code {fileCount, doneCount, unknownCount, projectStatus?}}；
     *         聚合查询恒返回一行，故不会返回 null
     */
    java.util.Map<String, Object> selectProjectStatus(@Param("projectId") String projectId);

    /**
     * 项目列表（分页用，带旁证统计与派生状态）。
     * <p>
     * 与 {@link #searchCandidates} 的区别：这是**管理页面**的全量列表，
     * 带任务数与派生项目状态；search 只服务派发下拉。
     *
     * @param query 查询条件（{@code projectName} 模糊匹配；分页由 PageHelper 接管）
     * @return 项目列表
     */
    java.util.List<SysProjectVo> selectProjectList(SysProject query);

    /**
     * 新增项目
     *
     * @param project 项目
     * @return 影响行数
     */
    int insertSysProject(SysProject project);
}
