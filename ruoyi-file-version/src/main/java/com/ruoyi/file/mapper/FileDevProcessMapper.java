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
     * 工序级换人：只换这一道工序的开发人员（where 带 {@code status='0'}，只允许换未开始的工序）。
     */
    int reassignProcessDevUser(@Param("processId") String processId,
            @Param("devUserId") Long devUserId,
            @Param("devUserName") String devUserName);

    /**
     * 按「任务 + 支线 + 工序编码」整批换人：一次派发 N 张表产生的同编码工序一起换。
     * <p>
     * 不带旧人条件：追加表时同编码工序可能分属多人，只换匹配旧人的那部分会让
     * 其余工序换不到且在本列表不可达。只作用于未开始（{@code status='0'}）的工序。
     *
     * @param taskId      任务ID
     * @param lineType    支线编码
     * @param processCode 工序编码
     * @param devUserId   新开发人员ID
     * @param devUserName 新开发人员账号
     * @return 影响行数
     */
    int reassignProcessesByScope(@Param("taskId") Long taskId,
                                 @Param("lineType") String lineType,
                                 @Param("processCode") String processCode,
                                 @Param("devUserId") Long devUserId,
                                 @Param("devUserName") String devUserName);

    /**
     * 某个任务下的工序清单，按顺序号排。
     */
    List<FileDevProcess> selectByTaskId(@Param("taskId") Long taskId);

    /**
     * 一批任务下的工序，按任务与顺序号排。
     * <p>
     * 供「全部任务」视图分页装配工序，避免逐任务查询（N+1）；
     * 只返回 {@code task_id} 在给定集合内的行。
     *
     * @param taskIds 任务ID集合，不得为空（调用方需先判空）
     * @return 这些任务下的工序，按 {@code task_id, seq_no} 升序
     */
    List<FileDevProcess> selectProcessesByTaskIds(@Param("taskIds") List<Long> taskIds);

    /**
     * 全部数据组工。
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
     * 统计某条线（一次人员级派发）下未完成（status != '2'）的过程数量。
     *
     * @param assignId 人员级派发记录ID
     * @return 未完成数量
     */
    int countUnfinishedByAssignId(@Param("assignId") String assignId);

    /**
     * 某支线下未完成的工序数（数据组首页卡片，全组共有口径，不按 dev_user_id 过滤）。
     *
     * @param lineType 支线编码（数据组为 {@code data}）
     * @return 未完成工序数（状态 '0' / '1'；'9' 已作废不算）
     */
    int countUnfinishedByLineType(@Param("lineType") String lineType);

    /**
     * 某支线下已完成的工序数（数据组首页卡片）。
     *
     * @param lineType 支线编码（数据组为 {@code data}）
     * @return 已完成（status='2'）的工序数
     */
    int countFinishedByLineType(@Param("lineType") String lineType);

    /**
     * 某组下待验收的过程（status='1'）—— 组派发人员的待办。
     */
    List<MyTaskVo> selectPendingVerifyProcesses(@Param("lineTypes") List<String> lineTypes);

    /**
     * 「我的任务」页：按开发人员查过程清单（含需求展示信息）。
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
     * where 带 {@code status = '0'}，并发下只有一次能生效。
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
     * 组长退回工序：待验收(1) → 未开始(0)，并清空 {@code dev_finish_time}。
     * <p>
     * 退回意见写进 {@code verify_remark}；退回后开发人员重新在「待完成」里看到它。
     *
     * @param processId 工序ID
     * @param remark    退回意见（可选）
     * @return 影响行数（where 带 status='1'，并发下为 0 说明状态已被改）
     */
    int markProcessRejectedByLeader(@Param("processId") String processId,
                                    @Param("remark") String remark);

    /**
     * 自助式组（数据组）的直接完成：{@code status '0'} 直接置 {@code '2'}，
     * 同时把 {@code dev_user_id} 写成认领人。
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
     * 派发人员验收过程（where 带 {@code status = '1'}，并发下只有一次生效）。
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
     * 取「同批次」的工序：同任务 + 同支线 + 同工序编码，且处于指定状态。
     * <p>
     * 一次派发 N 张表会建 N 道同编码工序（仅 file_id 不同），
     * 它们构成一个批次，开发提交 / 派发人员验收都应一次作用于整批。
     * 数据组的工序无 task_id，不适用本方法。
     *
     * @param taskId      任务ID
     * @param lineType    支线编码
     * @param processCode 工序编码
     * @param status      工序状态（如 '0' 未开始 / '1' 待验收）
     * @return 同批次工序
     */
    List<FileDevProcess> selectBatchByScope(@Param("taskId") Long taskId,
                                            @Param("lineType") String lineType,
                                            @Param("processCode") String processCode,
                                            @Param("status") String status);

    /**
     * 按「任务 + 支线 + 工序编码」批量提交：'0' → '1'。
     * <p>
     * 附件由调用方为每道工序各写一条（同一物理文件），故本方法逐道更新。
     *
     * @param taskId      任务ID
     * @param lineType    支线编码
     * @param processCode 工序编码
     * @param devUserId   提交人ID；只更新归该开发人员的工序，避免改到他人名下
     * @param attachPath  附件物理路径（可空）
     * @param attachName  附件原始名（可空）
     * @param devRemark   开发说明（可空）
     * @return 影响行数
     */
    int markProcessFinishedByScope(@Param("taskId") Long taskId,
                                   @Param("lineType") String lineType,
                                   @Param("processCode") String processCode,
                                   @Param("devUserId") Long devUserId,
                                   @Param("attachPath") String attachPath,
                                   @Param("attachName") String attachName,
                                   @Param("devRemark") String devRemark);

    /**
     * 临时派单（返工）：把某任务下从某道工序起（{@code seq_no >= }）的工序就地归零，
     * 交回未开始状态并改派给指定开发人员，附件与验收痕迹一并清空。
     *
     * @param taskId      任务ID
     * @param fromSeqNo   返工点工序序号（含它）
     * @param devUserId   改派给谁
     * @param devUserName 改派人的账号
     * @return 影响行数
     */
    int resetProcessesFromSeq(@Param("taskId") Long taskId,
                              @Param("fromSeqNo") Integer fromSeqNo,
                              @Param("devUserId") Long devUserId,
                              @Param("devUserName") String devUserName);

    /**
     * 删除某任务中 {@code seq_no >= fromSeqNo} 的工序行。
     * <p>
     * 与 {@code FileDevProcessHistMapper.archiveFromSeq} 配对：先把旧行搬到历史表，
     * 再删主表同批行。两步必须同一事务 —— 中间失败会留下重复数据。
     *
     * @param taskId    任务ID
     * @param fromSeqNo 起始序号（含）
     * @return 删除行数
     */
    int deleteFromSeq(@Param("taskId") Long taskId,
                      @Param("fromSeqNo") Integer fromSeqNo);

    /**
     * 某任务在某张表上的工序行（编辑任务时判断能否移除）。
     */
    List<FileDevProcess> selectByTaskAndFile(@Param("taskId") Long taskId,
                                            @Param("fileId") String fileId);

    /**
     * 删掉某任务在某张表上的全部工序（配合归档使用）。
     *
     * @return 删除行数
     */
    int deleteByTaskAndFile(@Param("taskId") Long taskId,
                            @Param("fileId") String fileId);

    /**
     * 按「任务 + 支线 + 工序编码」批量验收：'1' → 目标状态。
     *
     * @param taskId      任务ID
     * @param lineType    支线编码
     * @param processCode 工序编码
     * @param status      目标状态：'2' 已完成 / '0' 退回
     * @param verifyBy    验收人账号
     * @param verifyName  验收人昵称
     * @param verifyRemark 验收意见（可空）
     * @return 影响行数
     */
    int markProcessVerifiedByScope(@Param("taskId") Long taskId,
                                   @Param("lineType") String lineType,
                                   @Param("processCode") String processCode,
                                   @Param("status") String status,
                                   @Param("verifyBy") String verifyBy,
                                   @Param("verifyName") String verifyName,
                                   @Param("verifyRemark") String verifyRemark);

    /**
     * 任务重开时，把上次被强行关闭而作废的工序恢复为「未开始」(0)。
     * <p>
     * 只恢复 {@code verify_remark} 写明「任务被强行关闭」的那批；
     * 因其它原因置为 9 的不动，避免误复活。
     *
     * @param taskId 任务ID
     * @return 影响行数
     */
    int restoreVoidByTaskId(@Param("taskId") Long taskId);

    /**
     * 把一道「不适用」工序恢复为可派：先前被派发人员结束本线跳过，现在又要真派。
     * <p>
     * 只改带 {@code 【不适用】} 标记、且仍为 {@code '9'} 的那道，
     * 历史「强行关闭」留下的作废工序不受影响。
     *
     * @param processId   工序ID
     * @param devUserId   新开发人员ID
     * @param devUserName 新开发人员账号
     * @return 影响行数
     */
    int restoreNotApplicableProcess(@Param("processId") String processId,
                                    @Param("devUserId") Long devUserId,
                                    @Param("devUserName") String devUserName);

    /**
     * 更换开发人员：把某条线下尚未开始的过程（{@code status = '0'}）改派给新的人；
     * 已提交（1）与已完成（2）的过程保持原样。
     *
     * @param assignId    人员级派发记录ID（一条线）
     * @param devUserId   新开发人员ID
     * @param devUserName 新开发人员账号
     * @return 影响行数（被改派的过程数）
     */
    int reassignUnstartedProcesses(@Param("assignId") String assignId,
                                   @Param("devUserId") Long devUserId,
                                   @Param("devUserName") String devUserName);

    /**
     * 版本升级：把某任务下某张表尚未完结的工序（'0' 未开始 / '1' 待验收）置为作废('9')。
     * <p>
     * 工业化线作废旧任务时用。已完成('2') 的不动。
     *
     * @param taskId    任务ID
     * @param fileId    需求表ID
     * @param devRemark 作废原因
     * @return 影响行数
     */
    int voidUnfinishedByFileAndTask(@Param("taskId") Long taskId,
                                    @Param("fileId") String fileId,
                                    @Param("devRemark") String devRemark);

    /**
     * 版本升级：把某任务下某张表待验收的工序（'1'）置为已通过('2')。
     * <p>
     * 系统组收口用：这张表的活已经干完，只是任务被其他表拖着。
     *
     * @param taskId       任务ID
     * @param fileId       需求表ID
     * @param verifyBy     验收人账号
     * @param verifyName   验收人显示名
     * @param verifyRemark 验收备注
     * @return 影响行数
     */
    int passPendingByFileAndTask(@Param("taskId") Long taskId,
                                 @Param("fileId") String fileId,
                                 @Param("verifyBy") String verifyBy,
                                 @Param("verifyName") String verifyName,
                                 @Param("verifyRemark") String verifyRemark);

    /**
     * 版本升级：把某任务下某张表未开始的工序（'0'）置为作废('9')。
     * <p>
     * 系统组收口用：这张表已升版，旧版本里还没开工的工序不再需要做。
     *
     * @param taskId    任务ID
     * @param fileId    需求表ID
     * @param devRemark 作废原因
     * @return 影响行数
     */
    int voidUnstartedByFileAndTask(@Param("taskId") Long taskId,
                                   @Param("fileId") String fileId,
                                   @Param("devRemark") String devRemark);

    /**
     * 组包工序提交时写包名；圈定口径与提交一致（任务 + 支线 + 编码 + 本人）。
     */
    int updatePackageNameByScope(@Param("taskId") Long taskId,
                                 @Param("lineType") String lineType,
                                 @Param("processCode") String processCode,
                                 @Param("devUserId") Long devUserId,
                                 @Param("packageName") String packageName);

    /** 无任务的工序按主键写包名 */
    int updatePackageNameById(@Param("processId") String processId,
                              @Param("packageName") String packageName);

    /** 一次派发的同编码工序一起写 SVN 地址 */
    int updateSvnUrlByScope(@Param("taskId") Long taskId,
                            @Param("lineType") String lineType,
                            @Param("processCode") String processCode,
                            @Param("devUserId") Long devUserId,
                            @Param("svnUrl") String svnUrl);

    /** 无任务的工序按主键写 SVN 地址 */
    int updateSvnUrlById(@Param("processId") String processId,
                         @Param("svnUrl") String svnUrl);

    /**
     * 按「派发记录 + 需求表」定位任务所挂的单号。
     * 组合派发与多表任务没有可用的 source_assign_id，退回按任务关联了该表匹配。
     *
     * @param assignId 组级派发记录 ID
     * @param fileId   需求表 ID
     * @return 单号；未挂单返回 null
     */
    String selectParamIdByAssignAndFile(@Param("assignId") String assignId,
                                        @Param("fileId") String fileId);

    /** 该单未结单任务数 */
    int countOpenTaskByParam(@Param("paramId") String paramId);

    /**
     * 把单号写到任务下已派出的组包及其后工序。
     *
     * @param taskId  任务 ID
     * @param paramId 单 ID
     * @return 更新行数
     */
    int bindParamIdToTaskProcesses(@Param("taskId") Long taskId,
                                   @Param("paramId") String paramId);

    /**
     * 该版本下未挂单的工业化任务：手动挂单时自动收拢。
     * 兼容历史：早期派发记录的 version_id 为空，按同文件归并。
     *
     * @param fileId    需求表 ID
     * @param versionId 版本 ID
     * @return 任务 ID 列表
     */
    java.util.List<Long> selectUnboundIndustrialTasks(@Param("fileId") String fileId,
                                                      @Param("versionId") String versionId);

    /**
     * 某工业化单下全部任务已派的工序。
     *
     * @param paramId 工业化单 ID
     * @return 工序记录，按任务、序号排序
     */
    List<FileDevProcess> selectByParamId(@Param("paramId") String paramId);

    /**
     * 任务挂的工业化单号。取该任务下 param_id 非空的工序，多道取同一值；未挂单返回 null。
     *
     * @param taskId 任务 ID
     * @return 工业化单 ID
     */
    String selectParamIdByTaskId(@Param("taskId") Long taskId);

    /**
     * 该单已派工序数；大于 0 时不允许再改数据类型。
     *
     * @param paramId 工业化单 ID
     * @return 工序数
     */
    int countProcessByParam(@Param("paramId") String paramId);
}
