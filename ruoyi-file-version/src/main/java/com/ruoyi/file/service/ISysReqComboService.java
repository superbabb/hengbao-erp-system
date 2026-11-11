package com.ruoyi.file.service;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.domain.SysReqCombo;
import com.ruoyi.file.domain.SysReqComboBatch;
import com.ruoyi.file.domain.SysReqComboElem;
import com.ruoyi.file.domain.SysReqComboItem;

/**
 * 组合派发 Service
 *
 * @author ruoyi
 */
public interface ISysReqComboService
{
    /** 要素列表 */
    List<SysReqComboElem> selectElemList(SysReqComboElem query);

    /** 新增或更新要素 */
    AjaxResult saveElem(SysReqComboElem elem);

    /** 停用要素 */
    AjaxResult disableElem(String elemId);

    /** 重新启用要素 */
    AjaxResult enableElem(String elemId);

    /**
     * 删除要素。已被未删除组合用到的槽位不允许删，否则组合成员数会失真。
     */
    AjaxResult deleteElem(String elemId);

    /** 可选入组合的需求表 */
    List<SysReqComboItem> selectCandidates(String keyword);

    /**
     * 按槽位选表生成组合。
     *
     * @param seatFiles 槽位序号 → 该槽位选中的需求表
     * @return 新增数、跳过数
     */
    AjaxResult generate(Map<Integer, List<String>> seatFiles);

    /** 历史组合分页 */
    List<SysReqCombo> selectComboList(SysReqCombo query);

    /**
     * 批次列表：一次「生成组合」一行，含实际未删除的组合数。
     *
     * @param keyword 要素快照关键词，可为空
     */
    List<SysReqComboBatch> selectBatchList(String keyword);

    /**
     * 批次详情：批次本身 + 其下全部未删除组合（含成员）。
     *
     * @param batchId 批次 ID
     * @return 批次与组合；批次不存在返回 null
     */
    Map<String, Object> selectBatchDetail(String batchId);

    /** 组合详情，含成员 */
    SysReqCombo selectComboDetail(String comboId);

    /** 某需求表所属的未删除组合，按未派发优先、创建时间倒序 */
    List<SysReqCombo> selectListByFileId(String fileId);

    /** 可派的组合（status='0'），含成员；供组合派发页使用。
     *  只有成员齐全（成员表均可用）的组合才标为可选，其余附带阻断原因 */
    List<SysReqCombo> selectDispatchableCombos(String keyword);

    /** 逻辑删。已派发、已完成的组合不允许删 */
    AjaxResult deleteCombo(String comboId);
}
