package com.ruoyi.file.mapper;

import com.ruoyi.file.domain.FileDevProcessHist;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 工序历史 Mapper —— 返工时把旧工序整行搬进历史表。
 * <p>
 * 归档行不参与任何业务查询，主表删除之后结单判定、我的任务、
 * 工序明细、汇总报告都只看主表，因此归档保留全部字段不影响新流程。
 *
 * @author ruoyi
 */
public interface FileDevProcessHistMapper
{
    /**
     * 把某任务中 {@code seq_no >= fromSeqNo} 的工序整行搬到历史表。
     * <p>
     * 与 {@code FileDevProcessMapper.deleteFromSeq} 配对使用：
     * 先 insert ... select 再 delete，两步必须同一事务。
     *
     * @param taskId         任务ID
     * @param fromSeqNo      起始序号（含）
     * @param archivedBy     归档操作人账号
     * @param archivedReason 归档原因
     * @param reworkRound    第几轮返工
     * @param archivedTaskNo 冗余任务编号
     * @return 归档行数
     */
    int archiveFromSeq(@Param("taskId") Long taskId,
                       @Param("fromSeqNo") Integer fromSeqNo,
                       @Param("archivedBy") String archivedBy,
                       @Param("archivedReason") String archivedReason,
                       @Param("reworkRound") Integer reworkRound,
                       @Param("archivedTaskNo") String archivedTaskNo);

    /**
     * 把某任务在某张表上的全部工序整行搬到历史表（移除需求表时用）。
     * <p>
     * 与 {@code FileDevProcessMapper.deleteByTaskAndFile} 配对使用，
     * 两步必须同一事务。
     *
     * @return 归档行数
     */
    int archiveByTaskAndFile(@Param("taskId") Long taskId,
                             @Param("fileId") String fileId,
                             @Param("archivedBy") String archivedBy,
                             @Param("archivedReason") String archivedReason,
                             @Param("reworkRound") Integer reworkRound,
                             @Param("archivedTaskNo") String archivedTaskNo);

    /**
     * 某任务的全部历史工序，按轮次与序号排序。
     *
     * @param taskId 任务ID
     * @return 历史行；无记录返回空列表
     */
    List<FileDevProcessHist> selectByTaskId(@Param("taskId") Long taskId);

    /**
     * 按原工序ID查一条历史行 —— 附件下载在主表查不到时回落这里。
     *
     * @param processId 原工序ID
     * @return 历史行；无记录返回 null
     */
    FileDevProcessHist selectByProcessId(@Param("processId") String processId);

    /**
     * 某任务已归档的最大返工轮次；从未返工返回 0。
     *
     * @param taskId 任务ID
     * @return 最大轮次，无则 0
     */
    int maxRoundByTaskId(@Param("taskId") Long taskId);
}
