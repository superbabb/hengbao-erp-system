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
     * 查询项目下**还没派到某组**的需求表（C-d / 2026-10-13）。
     * <p>
     * 这就是 C-e 的幂等判据：「已派过」按**本组**算 ——
     * 一张表若已有本组的任务（中间表关联），就不再重复派。
     * 不按「任何线」算：两条线互相独立，系统线派发不该因为
     * 这张表走过工业化线就跳过它（那会漏派）。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码（系统线固定 system）
     * @return 待派的需求表ID（按创建时间升序，第一个视为主文件）
     */
    java.util.List<String> selectDispatchableProjectFiles(@Param("projectId") String projectId,
                                                          @Param("groupCode") String groupCode);

    /**
     * 项目下的需求表清单（含「是否已派到本组」标记）（C-d / 2026-10-13）。
     *
     * @param projectId 项目ID
     * @param groupCode 组编码
     * @return 每项 {@code {fileId, fileName, reqCode, dispatched}}
     */
    java.util.List<java.util.Map<String, Object>> selectProjectFiles(@Param("projectId") String projectId,
                                                                    @Param("groupCode") String groupCode);

    /**
     * 新增项目
     *
     * @param project 项目
     * @return 影响行数
     */
    int insertSysProject(SysProject project);
}
