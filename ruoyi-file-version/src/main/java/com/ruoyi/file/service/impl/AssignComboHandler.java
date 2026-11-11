package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.enums.DevGroupEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.mapper.FileManageMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/** 组合派发处理器：按组合派发到工业化组。 */
@Slf4j
@Component
public class AssignComboHandler
{
    @Autowired
    private FileManageMapper fileManageMapper;

    /** 组合派发：读组合与成员 */
    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    @Autowired
    private AssignSupport support;

    /** 组合派发前查成员表是否还有未结单的工业化线任务 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    /** 准则一：查成员表是否曾经派发过工业化线 */
    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    /* ================================================================
       内部辅助
       ================================================================ */

    /**
     * 按组合派发到工业化组。
     * <p>
     * 成员表只做状态流转 40→50，不写组级派发记录 —— 派发主体是组合，
     * 有组合的表不在 sys_file_assign 里留工业化组记录，因此不会出现在工业化待派清单里。
     * 无组合的表仍走 {@link #assignToGroupInternal}，照旧写记录。
     */
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult assignComboToGroup(String comboId, String groupCode, String remark)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return AjaxResult.error("组合ID不能为空");
        }
        DevGroupEnum group = DevGroupEnum.of(groupCode);
        if (group == null)
        {
            return AjaxResult.error("无效的开发组：" + groupCode);
        }
        if (group != DevGroupEnum.INDUSTRIAL)
        {
            return AjaxResult.error("组合派发只能派给工业化组");
        }

        com.ruoyi.file.domain.SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
        if (combo == null || "1".equals(combo.getDelFlag()))
        {
            return AjaxResult.error("组合不存在");
        }
        if (!"0".equals(combo.getStatus()))
        {
            return AjaxResult.error("该组合已派发，不能重复下发");
        }

        java.util.List<com.ruoyi.file.domain.SysReqComboItem> items =
                sysReqComboMapper.selectItemsByComboId(comboId);
        if (items == null || items.isEmpty())
        {
            return AjaxResult.error("组合没有成员表");
        }

        // 预检：逐表收集问题，一次性列出是哪几张表。
        // 有组合的表没有工业化组派发记录，不能再用判重校验，只能查状态。
        java.util.List<String> problems = new java.util.ArrayList<>();
        for (com.ruoyi.file.domain.SysReqComboItem it : items)
        {
            String fid = it.getFileId();
            String name = StringUtils.isEmpty(it.getFileName()) ? fid : it.getFileName();
            FileManage fm = fileManageMapper.selectFileManageById(fid);
            if (fm == null)
            {
                problems.add("「" + name + "」需求表不存在");
                continue;
            }
            if ("1".equals(fm.getIsFolder()))
            {
                problems.add("「" + name + "」是文件夹，不可派发");
                continue;
            }
            String st = fm.getAuditStatus();
            if (!ReqStatusEnum.ARCHIVED.getCode().equals(st)
                    && !ReqStatusEnum.DEVELOPING.getCode().equals(st)
                    && !ReqStatusEnum.FINISHED.getCode().equals(st))
            {
                problems.add("「" + name + "」当前状态为「"
                        + ReqStatusEnum.labelOf(st) + "」，不可派发");
                continue;
            }
            /*
             * 准则一：派发过工业化线（含已关闭 / 已终止）→ 不可走组合。
             * 与「有组合的表不能单表派工业化组」互为正反。
             */
            if (hasIndustrialAssign(fid))
            {
                problems.add("「" + name + "」已派发过工业化线，不能再走组合");
            }
            /*
             * 准则二：成员表已单独派给本组且尚未结单 → 拒绝。
             * 同一支线两处并行会绕开工序判重，两边各做一半，收口时都算不清。
             */
            if (sysDevTaskMapper.countUnfinishedTaskByFileAndGroup(fid, group.getCode()) > 0)
            {
                problems.add("「" + name + "」已在工业化线单独派发且未结单，请先完成或终止那条线");
            }
        }
        if (!problems.isEmpty())
        {
            return AjaxResult.error("组合中有 " + problems.size() + " 张表无法派发："
                    + String.join("；", problems));
        }

        // 回写组合：主成员取槽位最小的那张，用于展示定位
        com.ruoyi.file.domain.SysReqComboItem main = items.get(0);
        for (com.ruoyi.file.domain.SysReqComboItem it : items)
        {
            if (it.getElemSeq() != null && main.getElemSeq() != null
                    && it.getElemSeq() < main.getElemSeq())
            {
                main = it;
            }
        }
        int rows = sysReqComboMapper.markComboAssigned(comboId, null, SecurityUtils.getUsername(), group.getCode());
        if (rows <= 0)
        {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return AjaxResult.error("该组合已派发，不能重复下发");
        }

        log.info("[AssignSvc] 组合 {} 已派发到{}，成员 {} 张，主表 {}",
                comboId, group.getLabel(), items.size(), main.getFileId());
        AjaxResult ok = AjaxResult.success("已派发到" + group.getLabel() + "，共 " + items.size() + " 张需求表");
        ok.put("comboId", comboId);
        ok.put("fileCount", items.size());
        return ok;
    }

    /**
     * 准则一：该表是否曾经派发过工业化线。
     * <p>不限关闭状态：已关闭、已终止的也算「派发过」。
     *
     * @param fileId 需求表 ID
     * @return true 表示派发过
     */
    private boolean hasIndustrialAssign(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return false;
        }
        com.ruoyi.file.domain.FileAssign q = new com.ruoyi.file.domain.FileAssign();
        q.setFileId(fileId);
        q.setGroupCode("industrial");
        q.setAssignLevel("group");
        java.util.List<com.ruoyi.file.domain.FileAssign> rows =
                fileAssignMapper.selectFileAssignList(q);
        return rows != null && !rows.isEmpty();
    }

    /**
     * 我派发的组合：只按派发人（账号）取已下发与已完成的。
     *
     * @param keyword 组合内需求表名片段，可为空
     * @return 组合派发记录
     */
    public java.util.List<com.ruoyi.file.domain.vo.ComboAssignVo> listMyAssignedCombos(String keyword)
    {
        return sysReqComboMapper.selectAssignedCombos(SecurityUtils.getUsername(), keyword);
    }

    /**
     * 某张需求表所属的已派发组合：时间线补组合节点的数据源。
     *
     * @param fileId 需求表 ID
     * @return 组合派发记录
     */
    public java.util.List<com.ruoyi.file.domain.vo.ComboAssignVo> listCombosOfFile(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return java.util.Collections.emptyList();
        }
        return sysReqComboMapper.selectAssignedCombosByFileId(fileId);
    }
}
