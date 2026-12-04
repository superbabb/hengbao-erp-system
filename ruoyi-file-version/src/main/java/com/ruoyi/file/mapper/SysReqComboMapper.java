package com.ruoyi.file.mapper;

import java.util.List;

import com.ruoyi.file.domain.SysReqCombo;
import com.ruoyi.file.domain.SysReqComboBatch;
import com.ruoyi.file.domain.SysReqComboElem;
import com.ruoyi.file.domain.SysReqComboItem;
import org.apache.ibatis.annotations.Param;

/**
 * 组合派发 Mapper
 *
 * @author ruoyi
 */
public interface SysReqComboMapper
{
    /* ---------------- 要素 ---------------- */

    /** 要素列表，按 elem_seq 升序 */
    List<SysReqComboElem> selectElemList(SysReqComboElem query);

    SysReqComboElem selectElemById(@Param("elemId") String elemId);

    int insertElem(SysReqComboElem elem);

    int updateElem(SysReqComboElem elem);

    /** 物理删除要素。表无 del_flag，删前业务层需确认未被组合占用 */
    int deleteElem(@Param("elemId") String elemId);

    /** 该槽位被多少个未删除组合用到，删要素前的占用校验 */
    int countItemsByElemSeq(@Param("elemSeq") Integer elemSeq);

    /** 启用中的要素数 */
    int countActiveElem();

    /** 当前最大槽位序号，无记录时返回 0 */
    int selectMaxElemSeq();

    /* ---------------- 组合批次 ---------------- */

    int insertBatch(SysReqComboBatch batch);

    SysReqComboBatch selectBatchById(@Param("batchId") String batchId);

    /**
     * 批次列表（组合管理页的历史表）。
     *
     * @param keyword 要素快照关键词，可为空
     */
    java.util.List<SysReqComboBatch> selectBatchList(@Param("keyword") String keyword);

    /* ---------------- 组合 ---------------- */

    int insertCombo(SysReqCombo combo);

    int updateCombo(SysReqCombo combo);

    SysReqCombo selectComboById(@Param("comboId") String comboId);

    /** 按组合键查未删除的组合 */
    SysReqCombo selectComboByKey(@Param("comboKey") String comboKey);

    /** 历史组合分页 */
    List<SysReqCombo> selectComboList(SysReqCombo query);

    /** 逻辑删 */
    int softDeleteCombo(@Param("comboId") String comboId);

    /** 回写派发结果 */
    int markComboAssigned(@Param("comboId") String comboId,
                          @Param("assignId") String assignId,
                          @Param("assignBy") String assignBy,
                          @Param("groupCode") String groupCode);

    /**
     * 终止组合：只置终止标记，status 保持 '1'。
     * 与 {@code sys_file_assign.close_flag} 同语义 —— 派发历史保留，可重复终止时返回 0。
     */
    int markComboClosed(@Param("comboId") String comboId,
                        @Param("closeBy") String closeBy,
                        @Param("closeByName") String closeByName,
                        @Param("closeRemark") String closeRemark);

    /** 某需求表所属的未删除组合，按已派发优先、创建时间倒序 */
    List<SysReqCombo> selectCombosByFileId(@Param("fileId") String fileId);

    /**
     * 可派的组合：未删除、未派发（status='0'）。
     *
     * @param keyword 组合键或名称片段，可为空
     */
    List<SysReqCombo> selectDispatchableCombos(@Param("keyword") String keyword);

    /** 组合完成：status 1 → 2，返回更新行数 */
    int markComboFinished(@Param("comboId") String comboId);

    /**
     * 该表所属、尚未完成的组合数。
     * status in ('0','1') 且未 close：未派发也算，避免表被收口到 60 后组合再也派不出去。
     */
    int countUnfinishedComboByFile(@Param("fileId") String fileId);

    /** 该表所属的未删除组合数，用于生成时提示 */
    int countCombosByFile(@Param("fileId") String fileId);

    /* ---------------- 成员 ---------------- */

    int batchInsertItems(@Param("items") List<SysReqComboItem> items);

    /** 成员清单，带需求表名与编号 */
    List<SysReqComboItem> selectItemsByComboId(@Param("comboId") String comboId);

    List<SysReqComboItem> selectItemsByComboIds(@Param("comboIds") List<String> comboIds);

    /**
     * 这些需求表已被哪些其他组合占用。
     *
     * @param fileIds       待校验的需求表
     * @param excludeComboId 排除的组合，可为空
     * @return 命中的成员行
     */
    List<SysReqComboItem> selectItemsInOtherCombos(@Param("fileIds") List<String> fileIds,
                                                   @Param("excludeComboId") String excludeComboId);

    /** 按 ID 批量取需求表信息，附当前版本 */
    List<SysReqComboItem> selectFilesByIds(@Param("fileIds") List<String> fileIds);

    /* ---------------- 「已派发」页签的组合视图 ---------------- */

    /**
     * 我派发的组合（已派发 / 已完成），带主成员名与工业化线任务进展。
     *
     * @param assignBy 派发人账号
     * @param keyword  组合内需求表名片段，可为空
     */
    List<com.ruoyi.file.domain.vo.ComboAssignVo> selectAssignedCombos(@Param("assignBy") String assignBy,
                                                                     @Param("keyword") String keyword);

    /**
     * 某张需求表所属的已派发组合，供时间线使用。
     *
     * @param fileId 需求表 ID
     */
    List<com.ruoyi.file.domain.vo.ComboAssignVo> selectAssignedCombosByFileId(@Param("fileId") String fileId);

    /* ---------------- 候选需求表 ---------------- */

    /**
     * 可选入组合的需求表：已归档且不在任何未删除组合中。
     *
     * @param keyword 需求表名或需求编号片段，可为空
     */
    List<SysReqComboItem> selectCandidateFiles(@Param("keyword") String keyword);
}
