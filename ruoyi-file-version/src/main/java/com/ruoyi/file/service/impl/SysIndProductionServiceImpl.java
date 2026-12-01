package com.ruoyi.file.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndProduction;
import com.ruoyi.file.domain.SysIndProductionCode;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.SysIndParamMapper;
import com.ruoyi.file.mapper.SysIndProductionMapper;
import com.ruoyi.file.service.ISysIndProductionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工业化生产单 Service 实现。
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class SysIndProductionServiceImpl implements ISysIndProductionService
{
    /** 允许的数据类型 */
    private static final List<String> DATA_TYPES = java.util.Arrays.asList(
            SysIndProduction.TYPE_FORMAL, SysIndProduction.TYPE_TEST, SysIndProduction.TYPE_NONE);

    @Autowired
    private SysIndProductionMapper sysIndProductionMapper;

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private AssignProductionHandler assignProductionHandler;

    @Override
    public SysIndProduction selectById(String productionId)
    {
        return sysIndProductionMapper.selectById(productionId);
    }

    @Override
    public SysIndProduction selectDetail(String productionId)
    {
        SysIndProduction p = sysIndProductionMapper.selectById(productionId);
        if (p != null)
        {
            p.setCodes(sysIndProductionMapper.selectCodes(productionId));
        }
        return p;
    }

    @Override
    public List<SysIndProduction> selectList(SysIndProduction query)
    {
        return sysIndProductionMapper.selectList(query);
    }

    @Override
    public List<SysIndProduction> selectSleeping(String reqKey, String chipModel, String dataType)
    {
        return sysIndProductionMapper.selectSleeping(
                SysIndProductionSupport.normalizeReqKey(reqKey), chipModel, dataType);
    }

    @Override
    public List<SysIndProduction> selectByFileId(String fileId)
    {
        return sysIndProductionMapper.selectByFileId(fileId);
    }

    @Override
    public SysIndProduction selectByTaskId(Long taskId)
    {
        return sysIndProductionMapper.selectByTaskId(taskId);
    }

    @Override
    public Map<String, Object> selectCreateOptions(String fileId)
    {
        Map<String, Object> out = new LinkedHashMap<>();
        FileManage fm = fileId == null ? null : fileManageMapper.selectFileManageById(fileId);
        out.put("fileId", fileId);
        out.put("fileName", fm == null ? null : fm.getFileName());

        // 该需求表在参数总表里的历史组合，供建单时直接选
        List<Map<String, Object>> combos = new ArrayList<>();
        Set<String> chips = new LinkedHashSet<>();
        Set<String> types = new LinkedHashSet<>();
        if (fm != null)
        {
            SysIndParam q = new SysIndParam();
            q.setReqFileName(fm.getFileName());
            List<SysIndParam> params = sysIndParamMapper.selectList(q);
            for (SysIndParam ip : params)
            {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("chipModel", ip.getChipModel());
                c.put("dataType", ip.getDataType());
                c.put("industrialCode", ip.getIndustrialCode());
                c.put("specName", ip.getSpecName());
                combos.add(c);
                chips.add(ip.getChipModel());
                types.add(ip.getDataType());
            }
        }
        out.put("combos", combos);
        out.put("chipModels", new ArrayList<>(chips));
        out.put("dataTypes", DATA_TYPES);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult create(SysIndProduction production)
    {
        if (production == null || StringUtils.isEmpty(production.getFileId()))
        {
            return AjaxResult.error("请先选择需求表");
        }
        String chip = SysIndProductionSupport.normalizeChipModel(production.getChipModel());
        if (StringUtils.isEmpty(chip))
        {
            return AjaxResult.error("请填写芯片型号");
        }
        String type = StringUtils.trim(production.getDataType());
        if (!DATA_TYPES.contains(type))
        {
            return AjaxResult.error("数据类型只能是正式数据 / 测试数据 / 无数据");
        }

        FileManage fm = fileManageMapper.selectFileManageById(production.getFileId());
        if (fm == null)
        {
            return AjaxResult.error("需求表不存在");
        }

        SysIndProduction exist = sysIndProductionMapper.selectByKey3(
                production.getFileId(), null, chip, type);
        if (exist != null)
        {
            return AjaxResult.error("该需求表已有相同芯片型号与数据类型的生产单");
        }

        String productionId = String.valueOf(IdUtil.getSnowflake().nextId());
        SysIndProduction p = new SysIndProduction();
        p.setProductionId(productionId);
        p.setFileId(production.getFileId());
        p.setReqKey(SysIndProductionSupport.normalizeReqKey(fm.getFileName()));
        p.setChipModel(chip);
        p.setDataType(type);
        p.setReqFileName(fm.getFileName());
        p.setStatus(SysIndProduction.STATUS_PENDING);
        p.setCreateBy(SecurityUtils.getUsername());
        sysIndProductionMapper.insert(p);

        // 工业化编号：建单时可以顺手挂上，也可以后续再补
        saveCodes(productionId, production.getCodes(), "manual");

        log.info("[IndProd] 新建生产单 {}：{} / {} / {}", productionId, fm.getFileName(), chip, type);
        p.setCodes(sysIndProductionMapper.selectCodes(productionId));
        return AjaxResult.success("已创建生产单", p);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult update(SysIndProduction production)
    {
        if (production == null || StringUtils.isEmpty(production.getProductionId()))
        {
            return AjaxResult.error("缺少生产单 ID");
        }
        SysIndProduction old = sysIndProductionMapper.selectById(production.getProductionId());
        if (old == null)
        {
            return AjaxResult.error("生产单不存在");
        }
        SysIndProduction upd = new SysIndProduction();
        upd.setProductionId(production.getProductionId());
        upd.setPackageName(production.getPackageName());
        upd.setUpdateBy(SecurityUtils.getUsername());
        sysIndProductionMapper.update(upd);

        // 传了编号清单就整体替换
        if (production.getCodes() != null)
        {
            sysIndProductionMapper.deleteCodes(production.getProductionId());
            saveCodes(production.getProductionId(), production.getCodes(), "manual");
        }
        return AjaxResult.success("已保存");
    }

    @Override
    public AjaxResult sleep(String productionId, String reason)
    {
        SysIndProduction p = sysIndProductionMapper.selectById(productionId);
        if (p == null)
        {
            return AjaxResult.error("生产单不存在");
        }
        if (!SysIndProduction.STATUS_RUNNING.equals(p.getStatus()))
        {
            return AjaxResult.error("只有进行中的生产单可以休眠");
        }
        int n = sysIndProductionMapper.markSleep(productionId,
                StringUtils.isEmpty(reason) ? null : reason, SecurityUtils.getUsername());
        if (n == 0)
        {
            return AjaxResult.error("状态已变化，请刷新后重试");
        }
        return AjaxResult.success("已休眠");
    }

    @Override
    public AjaxResult resume(String productionId)
    {
        SysIndProduction p = sysIndProductionMapper.selectById(productionId);
        if (p == null)
        {
            return AjaxResult.error("生产单不存在");
        }
        if (!SysIndProduction.STATUS_SLEEP.equals(p.getStatus()))
        {
            return AjaxResult.error("只有已休眠的生产单可以重启");
        }
        int n = sysIndProductionMapper.markResume(productionId, SecurityUtils.getUsername());
        if (n == 0)
        {
            return AjaxResult.error("状态已变化，请刷新后重试");
        }
        return AjaxResult.success("已重启");
    }

    @Override
    public AjaxResult savePackageName(String productionId, String packageName)
    {
        if (StringUtils.isEmpty(productionId))
        {
            return AjaxResult.error("缺少生产单 ID");
        }
        sysIndProductionMapper.updatePackageName(productionId, packageName,
                SecurityUtils.getUsername());
        return AjaxResult.success("已保存包名");
    }

    @Override
    public AjaxResult dispatch(String productionId, List<Map<String, Object>> items, String remark)
    {
        return assignProductionHandler.dispatchProduction(productionId, items, remark);
    }

    @Override
    public AjaxResult delete(String productionId)
    {
        SysIndProduction p = sysIndProductionMapper.selectById(productionId);
        if (p == null)
        {
            return AjaxResult.error("生产单不存在");
        }
        if (p.getTaskId() != null)
        {
            return AjaxResult.error("生产单已派发，不能删除");
        }
        sysIndProductionMapper.softDelete(productionId, SecurityUtils.getUsername());
        return AjaxResult.success("已删除");
    }

    /**
     * 写入工业化编号。重复编号跳过，空编号忽略。
     *
     * @param productionId 生产单 ID
     * @param codes        编号清单
     * @param source       来源标记
     */
    private void saveCodes(String productionId, List<SysIndProductionCode> codes, String source)
    {
        if (codes == null || codes.isEmpty())
        {
            return;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (SysIndProductionCode c : codes)
        {
            String code = StringUtils.trim(c.getIndustrialCode());
            if (StringUtils.isEmpty(code) || !seen.add(code))
            {
                continue;
            }
            SysIndProductionCode row = new SysIndProductionCode();
            row.setId(String.valueOf(IdUtil.getSnowflake().nextId()));
            row.setProductionId(productionId);
            row.setIndustrialCode(code);
            row.setSpecName(c.getSpecName());
            row.setSource(StringUtils.isEmpty(c.getSource()) ? source : c.getSource());
            row.setCreateBy(SecurityUtils.getUsername());
            sysIndProductionMapper.insertCode(row);
        }
    }
}
