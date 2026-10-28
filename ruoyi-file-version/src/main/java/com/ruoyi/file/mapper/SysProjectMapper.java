package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.SysProject;
import com.ruoyi.file.domain.vo.SysProjectVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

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
     * 按名称精确匹配（只查未删除）。
     * <p>
     * 用于派发时判定「合并到已有项目」还是「新建项目」。
     * 历史上允许重名，故返回列表；调用方取第一条（建得最早）。
     *
     * @param projectName 项目名称
     * @return 同名项目列表，按创建时间升序；无匹配时为空列表
     */
    List<SysProject> selectByName(@Param("projectName") String projectName);

    /**
     * 模糊检索候选（带旁证统计），供派发页面下拉用
     *
     * @param keyword 名称片段；为空则返回最近的若干条
     * @return 候选列表
     */
    List<SysProjectVo> searchCandidates(@Param("keyword") String keyword);

    /**
     * 项目自身的属性（项目类型 / 分类 / 施工单号）。
     * <p>
     * {@code sys_project} 不存这三列，取自该项目最近一个任务，
     * 与 {@link #searchCandidates} 的回填口径一致。
     *
     * @param projectId 项目ID
     * @return {@code {projectType, category, orderNo}}；项目无任务时返回 null
     */
    Map<String, Object> selectLatestTaskAttrs(@Param("projectId") String projectId);

    /**
     * 项目下的需求表清单（含状态、含「是否已派到本组」标记），任务列表展开行用。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, auditStatus, dispatched}}
     */
    java.util.List<Map<String, Object>> selectProjectFiles(@Param("projectId") String projectId,
                                                           @Param("groupCode") String groupCode);

    /**
     * 项目状态聚合：项目状态由需求表派生，不存状态列。
     * <p>
     * 口径：全部 60 → {@code '60'}；否则取最落后那张的状态
     * （{@code audit_status} 为 NULL 时按 {@code '40'} 参与比较），
     * 最落后的已在 50/60 时统一报 {@code '50'}；
     * 另返回 {@code fileCount} / {@code doneCount} / {@code unknownCount}。
     * <p>
     * {@code projectStatus} 可能缺键：MyBatis 默认不把 null 值写入 Map。
     *
     * @param projectId 项目ID
     * @return {@code {fileCount, doneCount, unknownCount, projectStatus?}}；
     *         聚合查询恒返回一行，故不会返回 null
     */
    java.util.Map<String, Object> selectProjectStatus(@Param("projectId") String projectId);

    /**
     * 项目列表（分页用，带旁证统计与派生状态）。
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
