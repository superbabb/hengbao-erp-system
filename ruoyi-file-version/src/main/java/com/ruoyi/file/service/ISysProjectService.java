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
     * 项目下**待派到本组**的需求表 ID 列表（C-d / 2026-10-13）。
     * <p>
     * 即 C-e 的幂等：已派过的（本组已有任务）不再带出来。
     * 第一个视为主文件（写 {@code sys_dev_task.source_file_id}）。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 需求表ID列表（可能为空）
     */
    List<String> pendingFilesOf(String projectId, String groupCode);

    /**
     * 项目下的需求表清单（含「是否已派到本组」标记）（C-d / 2026-10-13）。
     * <p>
     * 供派发页面展示：接手人要能预见哪些表会被派、哪些会被跳过。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, dispatched}}
     */
    List<java.util.Map<String, Object>> filesOf(String projectId, String groupCode);

    /**
     * 解析派发时提交的项目。
     * <p>
     * 语义按「前端已把候选呈现给用户」设计：
     * <ul>
     *   <li>给了 {@code projectId} → 归入该项目（名称以库里的为准）</li>
     *   <li>没给 {@code projectId} 但有名称 → **新建**一个（允许重名，不拦截）</li>
     *   <li>都没给 → 返回 null，调用方按「无项目」处理</li>
     * </ul>
     *
     * @param projectId   选中的已有项目 ID，可为空
     * @param projectName 输入的项目名称，可为空
     * @return 生效的项目；无需项目时返回 null
     */
    SysProject resolveOrCreate(String projectId, String projectName);
}
