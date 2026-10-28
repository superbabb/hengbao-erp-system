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
     * 按名称解析派发时提交的项目：同名则合并到已有项目，无名则新建。
     * <p>
     * 名称为空时返回 {@code null}（本次派发不涉及项目）。
     * 名称重复时取建得最早的那一条（历史上允许重名）。
     *
     * @param projectName 项目名称
     * @return 生效的项目；名称为空时返回 null
     */
    SysProject resolveByName(String projectName);

    /**
     * 按名称精确匹配（只查未删除），按创建时间升序。
     * <p>
     * 用于判定本次派发是「新单」还是「升级」：命中即升级。
     */
    java.util.List<SysProject> selectByName(String projectName);

    /**
     * 项目自身的属性（项目类型 / 分类 / 施工单号），取自该项目最近一个任务。
     *
     * @param projectId 项目ID
     * @return {@code {projectType, category, orderNo}}；项目无任务时返回 null
     */
    java.util.Map<String, Object> latestTaskAttrs(String projectId);
}
