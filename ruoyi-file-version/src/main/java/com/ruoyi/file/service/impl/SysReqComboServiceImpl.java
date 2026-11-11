package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysReqCombo;
import com.ruoyi.file.domain.SysReqComboBatch;
import com.ruoyi.file.domain.SysReqComboElem;
import com.ruoyi.file.domain.SysReqComboItem;
import com.ruoyi.file.mapper.SysReqComboMapper;
import com.ruoyi.file.service.ISysReqComboService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组合派发 Service 实现
 *
 * @author ruoyi
 */
@Service
public class SysReqComboServiceImpl implements ISysReqComboService
{
    private static final Logger log = LoggerFactory.getLogger(SysReqComboServiceImpl.class);

    /** 单次生成的组合数上限，防止笛卡尔积膨胀 */
    private static final int MAX_COMBO_ONE_TIME = 500;

    /** 参与组合的要素数下限 */
    private static final int MIN_ELEM_COUNT = 2;

    /** 需求表已归档 */
    private static final String STATUS_ARCHIVED = "40";

    /** 需求表开发中：已派到组、尚未派完 */
    private static final String STATUS_DEVELOPING = "50";

    /** 需求表已完成：所有已派的线都做完（工业化线未必碰过） */
    private static final String STATUS_FINISHED = "60";

    /** 组合键成员分隔符 */
    private static final String KEY_SEP = "$";

    @Autowired
    private SysReqComboMapper sysReqComboMapper;

    /** 建组合时查需求表是否已有未结单的工业化线任务 */
    @Autowired
    private com.ruoyi.file.mapper.SysDevTaskMapper sysDevTaskMapper;

    /** 准则一：查该表是否曾经派发过工业化线 */
    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    @Override
    public List<SysReqComboElem> selectElemList(SysReqComboElem query)
    {
        return sysReqComboMapper.selectElemList(query == null ? new SysReqComboElem() : query);
    }

    @Override
    public AjaxResult saveElem(SysReqComboElem elem)
    {
        if (elem == null || StringUtils.isEmpty(elem.getElemName()))
        {
            return AjaxResult.error("要素名称不能为空");
        }
        if (StringUtils.isEmpty(elem.getElemId()))
        {
            elem.setElemId(String.valueOf(IdUtil.getSnowflake().nextId()));
            elem.setElemSeq(sysReqComboMapper.selectMaxElemSeq() + 1);
            elem.setStatus(StringUtils.isEmpty(elem.getStatus()) ? "0" : elem.getStatus());
            elem.setRequired(StringUtils.isEmpty(elem.getRequired()) ? "1" : elem.getRequired());
            elem.setCreateBy(SecurityUtils.getUsername());
            sysReqComboMapper.insertElem(elem);
        }
        else
        {
            elem.setUpdateBy(SecurityUtils.getUsername());
            sysReqComboMapper.updateElem(elem);
        }
        return AjaxResult.success();
    }

    @Override
    public AjaxResult disableElem(String elemId)
    {
        if (StringUtils.isEmpty(elemId))
        {
            return AjaxResult.error("要素不存在");
        }
        SysReqComboElem elem = sysReqComboMapper.selectElemById(elemId);
        if (elem == null)
        {
            return AjaxResult.error("要素不存在");
        }
        SysReqComboElem upd = new SysReqComboElem();
        upd.setElemId(elemId);
        upd.setStatus("1");
        upd.setUpdateBy(SecurityUtils.getUsername());
        sysReqComboMapper.updateElem(upd);
        return AjaxResult.success();
    }

    @Override
    public AjaxResult enableElem(String elemId)
    {
        if (StringUtils.isEmpty(elemId))
        {
            return AjaxResult.error("要素不存在");
        }
        SysReqComboElem elem = sysReqComboMapper.selectElemById(elemId);
        if (elem == null)
        {
            return AjaxResult.error("要素不存在");
        }
        // 槽位序号全局唯一，停用不释放，所以还原状态不会再撞号
        SysReqComboElem upd = new SysReqComboElem();
        upd.setElemId(elemId);
        upd.setStatus("0");
        upd.setUpdateBy(SecurityUtils.getUsername());
        sysReqComboMapper.updateElem(upd);
        return AjaxResult.success();
    }

    @Override
    public AjaxResult deleteElem(String elemId)
    {
        if (StringUtils.isEmpty(elemId))
        {
            return AjaxResult.error("要素不存在");
        }
        SysReqComboElem elem = sysReqComboMapper.selectElemById(elemId);
        if (elem == null)
        {
            return AjaxResult.error("要素不存在");
        }
        /*
         * 槽位被未删除组合用着就不能删：组合成员数按槽位算，
         * 删掉要素会让已有组合的成员数对不上。先停用即可达到不再生成新组合的效果。
         */
        int used = sysReqComboMapper.countItemsByElemSeq(elem.getElemSeq());
        if (used > 0)
        {
            return AjaxResult.error("该要素已被 " + used + " 个组合使用，无法删除；"
                    + "如需停止使用请改为停用");
        }
        sysReqComboMapper.deleteElem(elemId);
        return AjaxResult.success();
    }

    @Override
    public List<SysReqComboItem> selectCandidates(String keyword)
    {
        return sysReqComboMapper.selectCandidateFiles(keyword);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult generate(Map<Integer, List<String>> seatFiles)
    {
        List<SysReqComboElem> elems = sysReqComboMapper.selectElemList(activeQuery());
        if (elems.size() < MIN_ELEM_COUNT)
        {
            return AjaxResult.error("启用中的要素不足 " + MIN_ELEM_COUNT + " 个");
        }

        // 参与本次组合的槽位：必选要素必须有表；可选要素未选则不参与
        List<SysReqComboElem> seats = new ArrayList<>();
        Set<String> allFileIds = new LinkedHashSet<>();
        for (SysReqComboElem elem : elems)
        {
            List<String> fileIds = seatFiles == null ? null : seatFiles.get(elem.getElemSeq());
            if (fileIds == null || fileIds.isEmpty())
            {
                if ("1".equals(elem.getRequired()))
                {
                    return AjaxResult.error("要素「" + elem.getElemName() + "」未选择需求表");
                }
                continue;
            }
            for (String fid : fileIds)
            {
                if (StringUtils.isNotEmpty(fid) && !allFileIds.add(fid))
                {
                    return AjaxResult.error("同一需求表不能出现在多个要素中");
                }
            }
            seats.add(elem);
        }
        if (seats.size() < MIN_ELEM_COUNT)
        {
            return AjaxResult.error("参与组合的要素不足 " + MIN_ELEM_COUNT + " 个");
        }

        // 需求表校验：存在、已归档
        List<String> fileIdList = new ArrayList<>(allFileIds);
        List<SysReqComboItem> files = sysReqComboMapper.selectFilesByIds(fileIdList);
        Map<String, SysReqComboItem> fileMap = new HashMap<>();
        for (SysReqComboItem f : files)
        {
            fileMap.put(f.getFileId(), f);
        }
        for (String fid : fileIdList)
        {
            SysReqComboItem f = fileMap.get(fid);
            if (f == null)
            {
                return AjaxResult.error("需求表不存在：" + fid);
            }
            if (!STATUS_ARCHIVED.equals(f.getAuditStatus())
                    && !STATUS_DEVELOPING.equals(f.getAuditStatus())
                    && !STATUS_FINISHED.equals(f.getAuditStatus()))
            {
                return AjaxResult.error("需求表「" + f.getFileName() + "」尚未归档");
            }
            /*
             * 准则一：派发过工业化线（含已关闭 / 已终止）→ 永久不可进组合。
             * 单表派过工业化线的表不能再走组合，两者互为正反。
             */
            if (hasIndustrialAssign(fid))
            {
                return AjaxResult.error("需求表「" + f.getFileName()
                        + "」已派发过工业化线（含已完成的线），不能再加入组合");
            }
            /*
             * 准则二：已单独派发工业化线且未结单的表不能入组合。
             * 只有工业化线冲突：系统组 / 数据组与本组合无关，不影响。
             * 与派发侧的「有组合的表不走工业化线单表派」互为正反。
             */
            if (sysDevTaskMapper.countUnfinishedTaskByFileAndGroup(fid, "industrial") > 0)
            {
                return AjaxResult.error("需求表「" + f.getFileName()
                        + "」已单独派发工业化线且未结单，请先完成或终止那条线");
            }
        }

        // 规模保护
        long total = 1L;
        for (SysReqComboElem elem : seats)
        {
            total *= seatFiles.get(elem.getElemSeq()).size();
            if (total > MAX_COMBO_ONE_TIME)
            {
                return AjaxResult.error("组合数超过 " + MAX_COMBO_ONE_TIME + " 个，请减少选表数量");
            }
        }

        // 按 elemSeq 升序展开笛卡尔积
        List<List<SysReqComboItem>> acc = new ArrayList<>();
        acc.add(new ArrayList<>());
        for (SysReqComboElem elem : seats)
        {
            List<List<SysReqComboItem>> next = new ArrayList<>();
            for (List<SysReqComboItem> prefix : acc)
            {
                for (String fid : seatFiles.get(elem.getElemSeq()))
                {
                    List<SysReqComboItem> row = new ArrayList<>(prefix);
                    row.add(fileMap.get(fid));
                    next.add(row);
                }
            }
            acc = next;
        }

        // 已存在的组合键跳过，剩下的才做跨组合占用校验
        int skipped = 0;
        List<List<SysReqComboItem>> toCreate = new ArrayList<>();
        Set<String> newFileIds = new LinkedHashSet<>();
        for (List<SysReqComboItem> row : acc)
        {
            StringBuilder key = new StringBuilder();
            for (SysReqComboItem it : row)
            {
                if (key.length() > 0)
                {
                    key.append(KEY_SEP);
                }
                key.append(it.getFileId());
            }
            if (sysReqComboMapper.selectComboByKey(key.toString()) != null)
            {
                skipped++;
                continue;
            }
            toCreate.add(row);
            for (SysReqComboItem it : row)
            {
                newFileIds.add(it.getFileId());
            }
        }

        /*
         * 已入组的表可以再进新组合（重叠）。仅记日志便于排查，不阻断。
         * 同一次生成内多组合共享同一张表是笛卡尔积的必然，不在此列。
         */
        if (!newFileIds.isEmpty())
        {
            List<SysReqComboItem> occupied = sysReqComboMapper.selectItemsInOtherCombos(
                    new ArrayList<>(newFileIds), null);
            if (!occupied.isEmpty())
            {
                Set<String> names = new LinkedHashSet<>();
                for (SysReqComboItem o : occupied)
                {
                    names.add(o.getFileName());
                }
                log.info("[Combo] 本次生成的表中有 {} 张已属其他组合，允许重叠：{}",
                        names.size(), String.join("、", names));
            }
        }

        /*
         * 建批次：一次 generate 记一条，记录本次各要素各选了哪些表。
         * 必须先建再建组合，组合带着 batch_id 才能被明细页按批次查。
         * combo_count 取本次实际要建的数量，重复被跳过的已在上一步剔除。
         */
        String batchId = String.valueOf(IdUtil.getSnowflake().nextId());
        SysReqComboBatch batch = new SysReqComboBatch();
        batch.setBatchId(batchId);
        batch.setElemSnapshot(buildElemSnapshot(seats, seatFiles, fileMap));
        batch.setComboCount(toCreate.size());
        batch.setCreateBy(SecurityUtils.getUsername());
        sysReqComboMapper.insertBatch(batch);

        int created = 0;
        for (List<SysReqComboItem> row : toCreate)
        {
            StringBuilder key = new StringBuilder();
            StringBuilder label = new StringBuilder();
            for (SysReqComboItem it : row)
            {
                if (key.length() > 0)
                {
                    key.append(KEY_SEP);
                    label.append(KEY_SEP);
                }
                key.append(it.getFileId());
                label.append(it.getFileName());
            }

            String comboId = String.valueOf(IdUtil.getSnowflake().nextId());
            SysReqCombo combo = new SysReqCombo();
            combo.setComboId(comboId);
            combo.setComboKey(key.toString());
            combo.setComboLabel(label.toString());
            combo.setElemCount(row.size());
            combo.setBatchId(batchId);
            combo.setCreateBy(SecurityUtils.getUsername());
            sysReqComboMapper.insertCombo(combo);

            List<SysReqComboItem> items = new ArrayList<>();
            for (int i = 0; i < row.size(); i++)
            {
                SysReqComboItem src = row.get(i);
                SysReqComboItem item = new SysReqComboItem();
                item.setItemId(String.valueOf(IdUtil.getSnowflake().nextId()));
                item.setComboId(comboId);
                item.setElemSeq(seats.get(i).getElemSeq());
                item.setFileId(src.getFileId());
                item.setVersionId(src.getVersionId());
                items.add(item);
            }
            sysReqComboMapper.batchInsertItems(items);
            created++;
        }

        log.info("[Combo] 生成组合：新增 {} 个，已存在跳过 {} 个", created, skipped);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("created", created);
        data.put("skipped", skipped);
        AjaxResult result = AjaxResult.success("新增 " + created + " 个组合，跳过 " + skipped + " 个");
        result.putAll(data);
        return result;
    }

    @Override
    public List<SysReqComboBatch> selectBatchList(String keyword)
    {
        return sysReqComboMapper.selectBatchList(keyword);
    }

    @Override
    public Map<String, Object> selectBatchDetail(String batchId)
    {
        if (StringUtils.isEmpty(batchId))
        {
            return null;
        }
        SysReqComboBatch batch = sysReqComboMapper.selectBatchById(batchId);
        if (batch == null)
        {
            return null;
        }
        /*
         * 只取未删除的组合：已删的明细不应再出现在详情页。
         */
        SysReqCombo q = new SysReqCombo();
        q.setBatchId(batchId);
        List<SysReqCombo> combos = sysReqComboMapper.selectComboList(q);
        fillItems(combos);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("batch", batch);
        data.put("combos", combos);
        return data;
    }
    public List<SysReqCombo> selectComboList(SysReqCombo query)
    {
        List<SysReqCombo> list = sysReqComboMapper.selectComboList(query == null ? new SysReqCombo() : query);
        fillItems(list);
        return list;
    }

    @Override
    public SysReqCombo selectComboDetail(String comboId)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return null;
        }
        SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
        if (combo != null)
        {
            combo.setItems(sysReqComboMapper.selectItemsByComboId(comboId));
        }
        return combo;
    }

    @Override
    public List<SysReqCombo> selectListByFileId(String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return Collections.emptyList();
        }
        List<SysReqCombo> list = sysReqComboMapper.selectCombosByFileId(fileId);
        fillItems(list);
        return list;
    }

    @Override
    public List<SysReqCombo> selectDispatchableCombos(String keyword)
    {
        List<SysReqCombo> list = sysReqComboMapper.selectDispatchableCombos(keyword);
        fillItems(list);
        for (SysReqCombo combo : list)
        {
            markDispatchable(combo);
        }
        return list;
    }

    /**
     * 成员均可派（已归档或开发中）才算可派，否则给出阻断原因。
     * 成员失效（作废 / 驳回 / 删除）会让整组无法建任务，必须在选单时就挡下。
     */
    private void markDispatchable(SysReqCombo combo)
    {
        List<SysReqComboItem> items = combo.getItems();
        if (items == null || items.isEmpty())
        {
            combo.setDispatchable(Boolean.FALSE);
            combo.setBlockedReason("组合没有成员");
            return;
        }
        if (combo.getElemCount() != null && items.size() != combo.getElemCount())
        {
            combo.setDispatchable(Boolean.FALSE);
            combo.setBlockedReason("成员不齐（" + items.size() + "/" + combo.getElemCount() + "）");
            return;
        }
        List<String> bad = new ArrayList<>();
        for (SysReqComboItem it : items)
        {
            String name = StringUtils.isEmpty(it.getFileName()) ? it.getFileId() : it.getFileName();
            if (StringUtils.isEmpty(it.getAuditStatus()))
            {
                bad.add(name + " 不存在");
            }
            else if (!STATUS_ARCHIVED.equals(it.getAuditStatus())
                    && !STATUS_DEVELOPING.equals(it.getAuditStatus())
                    && !STATUS_FINISHED.equals(it.getAuditStatus()))
            {
                bad.add(name + " 状态为 " + it.getAuditStatus());
            }
        }
        if (!bad.isEmpty())
        {
            combo.setDispatchable(Boolean.FALSE);
            combo.setBlockedReason(String.join("；", bad));
            return;
        }
        combo.setDispatchable(Boolean.TRUE);
    }

    /**
     * 准则一：该表是否曾经派发过工业化线。
     * <p>
     * 不限关闭状态：已关闭、已终止的也算「派发过」。
     * 业务含义：单表派过工业化线的表不能再走组合；
     * 反之有组合的表不能单表派工业化组，两者互为正反。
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
        List<com.ruoyi.file.domain.FileAssign> rows = fileAssignMapper.selectFileAssignList(q);
        return rows != null && !rows.isEmpty();
    }

    @Override
    public AjaxResult deleteCombo(String comboId)
    {
        SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
        if (combo == null || "1".equals(combo.getDelFlag()))
        {
            return AjaxResult.error("组合不存在");
        }
        if (!"0".equals(combo.getStatus()))
        {
            return AjaxResult.error("已派发的组合不能删除");
        }
        sysReqComboMapper.softDeleteCombo(comboId);
        return AjaxResult.success();
    }

    /**
     * 本次各要素的取表快照，一行一个要素：「要素名：表a，表b」。
     * <p>
     * 要素名一并写入，要素后来改名或停用都不影响历史批次的展示。
     * 列宽 nvarchar(4000)，超出时截断 —— 截断比插入失败好。
     *
     * @param seats     参与本次的要素（有序）
     * @param seatFiles 要素序号 → 选中的需求表
     * @param fileMap   需求表 ID → 文件信息（取展示名）
     * @return 快照文本
     */
    private String buildElemSnapshot(List<SysReqComboElem> seats,
                                     Map<Integer, List<String>> seatFiles,
                                     Map<String, SysReqComboItem> fileMap)
    {
        StringBuilder sb = new StringBuilder();
        for (SysReqComboElem elem : seats)
        {
            List<String> ids = seatFiles == null ? null : seatFiles.get(elem.getElemSeq());
            if (ids == null || ids.isEmpty())
            {
                continue;
            }
            if (sb.length() > 0)
            {
                sb.append('\n');
            }
            sb.append(elem.getElemName()).append('：');
            for (int i = 0; i < ids.size(); i++)
            {
                if (i > 0)
                {
                    sb.append('，');
                }
                String fid = ids.get(i);
                SysReqComboItem it = fileMap == null ? null : fileMap.get(fid);
                sb.append(it != null && StringUtils.isNotEmpty(it.getFileName())
                        ? it.getFileName() : fid);
            }
        }
        String text = sb.toString();
        return text.length() > 3900 ? text.substring(0, 3900) : text;
    }

    /** 列表批量填充成员，避免逐行查询 */
    private void fillItems(List<SysReqCombo> list)
    {
        if (list == null || list.isEmpty())
        {
            return;
        }
        List<String> ids = new ArrayList<>();
        for (SysReqCombo c : list)
        {
            ids.add(c.getComboId());
        }
        List<SysReqComboItem> items = sysReqComboMapper.selectItemsByComboIds(ids);
        Map<String, List<SysReqComboItem>> grouped = new HashMap<>();
        for (SysReqComboItem it : items)
        {
            grouped.computeIfAbsent(it.getComboId(), k -> new ArrayList<>()).add(it);
        }
        for (SysReqCombo c : list)
        {
            List<SysReqComboItem> own = grouped.get(c.getComboId());
            c.setItems(own == null ? Collections.emptyList() : own);
        }
    }

    private SysReqComboElem activeQuery()
    {
        SysReqComboElem q = new SysReqComboElem();
        q.setStatus("0");
        return q;
    }
}
