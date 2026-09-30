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
     * 工序级换人（S3.5 第 2 项 / 2026-09-22）：只换**这一道**工序的开发人员。
     * <p>
     * where 带 {@code status='0'} —— 只允许换还没开始的工序；
     * 已提交('1')或已验收('2')的工序背后有附件与验收记录，直接换人会让记录对不上人。
     */
    int reassignProcessDevUser(@Param("processId") String processId,
            @Param("devUserId") Long devUserId,
            @Param("devUserName") String devUserName);

    /**
     * 某个任务下的工序清单（S3.5 第 2 项），按顺序号排。
     */
    List<FileDevProcess> selectByTaskId(@Param("taskId") Long taskId);

    /**
     * 全部数据组工序（2026-09-30，管理员调试页用）。
     * <p>
     * 数据组是自助式：工序不指定人、挂在**派发记录**下（没有任务），
     * 所以只能按 {@code line_type} 直接捞，不像其它线能顺着任务查。
     */
    List<FileDevProcess> selectDataLineProcesses();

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
     * 统计**某条线**（一次人员级派发）下未完成（status != '2'）的过程数量。
     * <p>
     * T27 层层验收用：为 0 时这条线才算「组派发人员验收完毕」，
     * 进而进入上级（开发组派发组长）的待验收。
     *
     * @param assignId 人员级派发记录ID
     * @return 未完成数量
     */
    int countUnfinishedByAssignId(@Param("assignId") String assignId);

    /**
     * 某支线下**未完成**的工序数（数据组首页卡片，2026-09-29）。
     * <p>
     * 数据组是自助式：工序不指定人、组内任一人可完成 ——
     * 所以统计是**全组共有**的口径，不按 dev_user_id 过滤。
     *
     * @param lineType 支线编码（数据组为 {@code data}）
     * @return 未完成工序数（状态 '0' / '1'；'9' 已作废不算）
     */
    int countUnfinishedByLineType(@Param("lineType") String lineType);

    /**
     * 某支线下**已完成**的工序数（数据组首页卡片，2026-09-29）。
     *
     * @param lineType 支线编码（数据组为 {@code data}）
     * @return 已完成（status='2'）的工序数
     */
    int countFinishedByLineType(@Param("lineType") String lineType);

    /**
     * T27：某组下**待验收**的过程（status='1'）—— 组派发人员的待办。
     */
    List<MyTaskVo> selectPendingVerifyProcesses(@Param("lineTypes") List<String> lineTypes);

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
                                 @Param("status") String status,
                                 @Param("groupCodes") List<String> groupCodes);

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

    /**
     * 组长退回工序（2026-09-28）：待验收(1) → 未开始(0)。
     * <p>
     * 与 {@link #markProcessFinished} 反向。退回后开发人员会重新在「待完成」里看到它，
     * 提交后可再次进入待验收 —— 这是**组长级**的动作，与组派发人员的退回
     * （走 verifyProcess）分开，因为两者权限角色不同。
     * <p>
     * {@code dev_finish_time} 清空：那记的是「开发人员什么时候交的」，
     * 退回后这活要重做，留着旧时间会让时间线与实际对不上。
     * 退回意见写进 {@code verify_remark}（复用现有列，不新增字段）。
     *
     * @param processId 工序ID
     * @param remark    退回意见（可选）
     * @return 影响行数（where 带 status='1'，并发下为 0 说明状态已被改）
     */
    int markProcessRejectedByLeader(@Param("processId") String processId,
                                    @Param("remark") String remark);

    /**
     * **自助式组**（数据组）的直接完成：{@code status '0'} 直接置 {@code '2'}。
     * 组内任一人点完成，这条线直接算结束。
     * 同时把 {@code dev_user_id} 写成**认领人** —— 原记录是未指定人的。
     *
     * @param processId   过程ID
     * @param devUserId   认领人ID
     * @param devUserName 认领人账号
     * @param attachPath  附件物理路径（可空）
     * @param attachName  附件原始名（可空）
     * @param devRemark   开发说明（可空）
     * @return 影响行数
     */
    int markProcessFinishedDirectly(@Param("processId") String processId,
                                    @Param("devUserId") Long devUserId,
                                    @Param("devUserName") String devUserName,
                                    @Param("attachPath") String attachPath,
                                    @Param("attachName") String attachName,
                                    @Param("devRemark") String devRemark);

    /**
     * 派发人员验收过程（T27，2026-09-20 新增）。
     * <p>
     * where 带 {@code status = '1'}：只有「待验收」能被验收，
     * 并发下只有一次生效，也避免把未提交的过程直接置为完成。
     *
     * @param processId    过程ID
     * @param status       目标状态：{@code '2'} 已完成 / {@code '0'} 退回未开始（可重新提交）
     * @param verifyBy     验收人账号
     * @param verifyName   验收人昵称
     * @param verifyRemark 验收意见（可空）
     * @return 影响行数
     */
    int markProcessVerified(@Param("processId") String processId,
                            @Param("status") String status,
                            @Param("verifyBy") String verifyBy,
                            @Param("verifyName") String verifyName,
                            @Param("verifyRemark") String verifyRemark);

    /**
     * 派发人员点「完成」时，把该任务下**未完结**（'0' / '1'）的工序一并置为「已完成」(2)。
     * <p>
     * 与「关闭任务」（强行关闭，不动工序）相对。记操作人与时间，便于回溯。
     *
     * @param taskId     任务ID
     * @param verifyBy   操作人账号
     * @param verifyName 操作人昵称
     * @param remark     备注（写明是随任务完成批量标记的）
     * @return 影响行数
     */
    int markProcessesFinishedByTaskId(@Param("taskId") Long taskId,
                                      @Param("verifyBy") String verifyBy,
                                      @Param("verifyName") String verifyName,
                                      @Param("remark") String remark);

    /**
     * 强行关闭任务时，把该任务下**未完结**（'0' / '1'）的工序一并置为「已作废」(9)。
     * <p>
     * '2'（已完成）的不动 —— 真验收过的活保持原样。'9' 是终态：
     * 判定「线是否完成」时会被排除（见 {@code countUnfinishedByTaskId}）。
     *
     * @param taskId 任务ID
     * @param remark 作废原因（写进 verify_remark，留痕）
     * @return 影响行数
     */
    int markProcessesVoidByTaskId(@Param("taskId") Long taskId,
                                  @Param("remark") String remark);

    /**
     * T13「更换开发人员」（2026-09-21 新增）：把某条线下**尚未开始**的过程改派给新的人。
     * <p>
     * {@code where} 带 {@code status = '0'}：已提交（1）与已完成（2）的过程**保持原样** ——
     * 那是上一个人做的工作，换人只影响还没开工的部分。
     *
     * @param assignId    人员级派发记录ID（一条线）
     * @param devUserId   新开发人员ID
     * @param devUserName 新开发人员账号
     * @return 影响行数（被改派的过程数）
     */
    int reassignUnstartedProcesses(@Param("assignId") String assignId,
                                   @Param("devUserId") Long devUserId,
                                   @Param("devUserName") String devUserName);
}
