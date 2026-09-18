package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.vo.MyTaskVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 开发过程记录 Mapper
 *
 * @author ruoyi
 */
public interface FileDevProcessMapper
{
    /**
     * 批量写入过程记录（派人时按线路模板一次性生成）
     *
     * @param list 过程记录集合
     * @return 影响行数
     */
    int batchInsertFileDevProcess(@Param("list") List<FileDevProcess> list);

    /**
     * 按需求ID查询全部过程（按线路、序号排序）
     *
     * @param fileId 需求ID
     * @return 过程记录集合
     */
    List<FileDevProcess> selectByFileId(String fileId);

    /**
     * 按派发记录ID查询过程
     *
     * @param assignId 派发记录ID
     * @return 过程记录集合
     */
    List<FileDevProcess> selectByAssignId(String assignId);

    /**
     * 按主键查询
     *
     * @param processId 过程ID
     * @return 过程记录
     */
    FileDevProcess selectByProcessId(String processId);

    /**
     * 统计某需求下未完成（status != '2'）的过程数量
     * <p>
     * 用于整单完成判定：为 0 时主线可由 50 开发中 → 60 已完成。
     *
     * @param fileId 需求ID
     * @return 未完成数量
     */
    int countUnfinishedByFileId(String fileId);

    /**
     * 统计某需求某线路下的过程数量
     *
     * @param fileId   需求ID
     * @param lineType 线路类型
     * @return 过程数量
     */
    int countByFileIdAndLine(@Param("fileId") String fileId, @Param("lineType") String lineType);

    /**
     * 「我的任务」页：按开发人员查过程清单（含需求展示信息）。
     * <p>
     * 一次 join 带出需求名/编号/项目名，避免前端逐条回查。
     *
     * @param devUserId 开发人员ID（对应登录用户）
     * @param status   过程状态筛选；为空则不过滤
     * @return 任务行
     */
    List<MyTaskVo> selectMyTasks(@Param("devUserId") Long devUserId,
                                 @Param("status") String status);

    /**
     * 开发人员标记过程完成（0 未开始 → 1 待验收）。
     * <p>
     * where 里带 {@code status = '0'}：并发下只有一次能生效，
     * 也避免把已验收/已完成的记录打回未审状态。
     *
     * @param processId  过程ID
     * @param attachPath 附件物理路径（可空）
     * @param attachName 附件原始名（可空）
     * @param devRemark  开发说明（可空）
     * @return 影响行数
     */
    int markProcessFinished(@Param("processId") String processId,
                            @Param("attachPath") String attachPath,
                            @Param("attachName") String attachName,
                            @Param("devRemark") String devRemark);
}
