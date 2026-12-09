package com.ruoyi.file.service.impl;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cn.hutool.core.util.IdUtil;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.SysIndParam;
import com.ruoyi.file.domain.SysIndParamLog;
import com.ruoyi.file.domain.SysIndModule;
import com.ruoyi.file.mapper.SysIndParamMapper;
import com.ruoyi.file.service.ISysIndParamService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 工业化参数总表 Service 实现
 * <p>
 * 只处理 5 个业务列：芯片型号 / 数据类型 / 项目需求表名 / 生产规范名称 / 工业化编号。
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class SysIndParamServiceImpl implements ISysIndParamService
{

    /** 一次导入的行数上限 */
    private static final int MAX_ROWS = 20000;

    /** 工业化编号列的表头，缺这一列直接拒绝导入 */
    private static final String HEADER_CODE = "工业化编号";

    /** 编号标准长度，非 14 位只警告不拒绝 */
    private static final int CODE_STD_LEN = 14;

    private static final List<String> DATA_TYPES = java.util.Arrays.asList("正式数据", "测试数据", "无数据");

    /**
     * 表头名 → 字段名，只识别 5 个业务列。
     * 匹配时先做去空格小写，故别名也用小写。
     */
    private static final Map<String, String> HEADER_MAP = new HashMap<>();
    static
    {
        HEADER_MAP.put("芯片型号", "chipModel");
        HEADER_MAP.put("芯片", "chipModel");
        HEADER_MAP.put("数据类型", "dataType");
        HEADER_MAP.put("数据", "dataType");
        HEADER_MAP.put("项目需求表名称", "reqFileName");
        HEADER_MAP.put("需求表名称", "reqFileName");
        HEADER_MAP.put("项目需求表", "reqFileName");
        HEADER_MAP.put("生产规范名称", "specName");
        HEADER_MAP.put("生产规范", "specName");
        HEADER_MAP.put("规范名称", "specName");
        HEADER_MAP.put("工业化编号", "industrialCode");
        HEADER_MAP.put("编号", "industrialCode");
        HEADER_MAP.put("工业化编码", "industrialCode");
    }

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysIndModuleMapper sysIndModuleMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysIndProdTaskMapper sysIndProdTaskMapper;

    @Autowired
    private com.ruoyi.file.mapper.FileAssignMapper fileAssignMapper;

    @Autowired
    private com.ruoyi.file.mapper.SysReqComboMapper sysReqComboMapper;

    @Override
    public List<SysIndParam> selectList(SysIndParam query)
    {
        return sysIndParamMapper.selectList(query == null ? new SysIndParam() : query);
    }

    @Override
    public SysIndParam selectById(String paramId)
    {
        return StringUtils.isEmpty(paramId) ? null : sysIndParamMapper.selectById(paramId);
    }

    @Override
    public List<SysIndParamLog> selectLogs(String paramId)
    {
        return StringUtils.isEmpty(paramId) ? new ArrayList<>() : sysIndParamMapper.selectLogs(paramId);
    }

    /* ================================================================
       导入
       ================================================================ */

    @Override
    public Map<String, Object> previewImport(MultipartFile file)
    {
        Map<String, Object> out = new LinkedHashMap<>();
        Parsed parsed;
        try
        {
            parsed = parse(file);
        }
        catch (Exception e)
        {
            log.warn("[IndParam] 预览解析失败", e);
            out.put("ok", false);
            out.put("message", "文件解析失败：" + e.getMessage());
            return out;
        }

        out.put("ok", parsed.errors.isEmpty());
        out.put("errors", parsed.errors);
        out.put("totalRows", parsed.rows.size());
        // 工业化编号为空的行不入库，预览时先把数量报出来
        out.put("droppedRows", parsed.droppedRows);
        out.put("importableRows", parsed.rows.size() - parsed.droppedRows);
        out.put("mappedColumns", parsed.mappedColumns);
        out.put("ignoredColumns", parsed.ignoredColumns);
        out.put("warnSummary", parsed.warnSummary);
        out.put("sample", parsed.sample);
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult doImport(MultipartFile file)
    {
        Parsed parsed;
        try
        {
            parsed = parse(file);
        }
        catch (Exception e)
        {
            log.warn("[IndParam] 导入解析失败", e);
            return AjaxResult.error("文件解析失败：" + e.getMessage());
        }
        if (!parsed.errors.isEmpty())
        {
            return AjaxResult.error(String.join("；", parsed.errors));
        }
        if (parsed.rows.isEmpty())
        {
            return AjaxResult.error("文件没有数据行");
        }
        if (sysIndParamMapper.countImportByHash(parsed.fileHash) > 0)
        {
            return AjaxResult.error("该文件已导入过，如需重新导入请先清理已有参数");
        }

        String batchNo = "IMP" + new SimpleDateFormat("yyyyMMddHHmmss").format(new Date());
        String operUser = SecurityUtils.getUsername();
        int inserted = 0;
        int updated = 0;
        int skipped = 0;

        for (SysIndParam row : parsed.rows)
        {
            row.setImportBatch(batchNo);
            row.setCreateBy(operUser);
            row.setUpdateBy(operUser);
            // spec_name 是唯一键的一列，不能留 NULL（SQL Server 把 NULL 当相等会撞唯一索引）
            if (row.getSpecName() == null)
            {
                row.setSpecName("");
            }

            String code = trimToNull(row.getIndustrialCode());
            if (code == null)
            {
                // 工业化编号为空的行不入库（业务方 2026-11-16 决定）
                skipped++;
                continue;
            }
            SysIndParam existing = sysIndParamMapper.selectByKey5(
                    row.getChipModel(), row.getDataType(), row.getReqFileName(),
                    row.getSpecName(), code);
            if (existing != null)
            {
                row.setParamId(existing.getParamId());
                sysIndParamMapper.update(row);
                updated++;
            }
            else
            {
                row.setParamId(newId());
                sysIndParamMapper.insert(row);
                inserted++;
            }
        }

        // 导入只记批次，不逐字段记日志
        SysIndParamLog summary = new SysIndParamLog();
        summary.setLogId(newId());
        summary.setParamId("");
        summary.setChangeType("import");
        summary.setFieldName("batch");
        summary.setNewValue("fileHash=" + parsed.fileHash
                + " 新增" + inserted + " 更新" + updated + " 跳过" + skipped);
        summary.setBatchNo(batchNo);
        summary.setOperBy(operUser);
        sysIndParamMapper.insertLog(summary);

        log.info("[IndParam] 导入完成 batch={} 新增={} 更新={} 跳过={}", batchNo, inserted, updated, skipped);
        AjaxResult ok = AjaxResult.success("新增 " + inserted + " 行，更新 " + updated
                + " 行，跳过 " + skipped + " 行");
        ok.put("batchNo", batchNo);
        ok.put("inserted", inserted);
        ok.put("updated", updated);
        ok.put("skipped", skipped);
        ok.put("warnSummary", parsed.warnSummary);
        return ok;
    }

    /* ================================================================
       编辑与删除
       ================================================================ */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateParam(SysIndParam param)
    {
        if (param == null || StringUtils.isEmpty(param.getParamId()))
        {
            return AjaxResult.error("参数不存在");
        }
        SysIndParam old = sysIndParamMapper.selectById(param.getParamId());
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("参数不存在");
        }
        param.setUpdateBy(SecurityUtils.getUsername());

        // 编号不允许清空：库内该列是 NOT NULL，且空编号不参与入库
        String newCode = trimToNull(param.getIndustrialCode());
        if (newCode == null)
        {
            return AjaxResult.error("工业化编号不能为空");
        }
        if (param.getSpecName() == null)
        {
            param.setSpecName("");
        }

        // 编号改动要判重：唯一索引兜底，但先给出可读提示
        if (!newCode.equals(old.getIndustrialCode()))
        {
            SysIndParam dup = sysIndParamMapper.selectByCode(newCode);
            if (dup != null && !dup.getParamId().equals(old.getParamId()))
            {
                return AjaxResult.error("工业化编号「" + newCode + "」已被其他记录占用");
            }
        }
        if (param.getDataType() != null && !param.getDataType().equals(old.getDataType()))
        {
            if (sysIndProdTaskMapper.countProcessByParam(old.getParamId()) > 0)
            {
                return AjaxResult.error("该单已派过工序，不能修改数据类型");
            }
            String comboId = trimToNull(old.getComboId());
            SysIndParam clash = sysIndParamMapper.selectByTriple(
                    comboId == null ? old.getFileId() : null,
                    comboId == null ? old.getVersionId() : null,
                    comboId, old.getChipModel(), param.getDataType(), old.getParamId());
            if (clash != null)
            {
                return AjaxResult.error("该需求表 / 模块 / 数据类型 已建单「"
                        + clash.getIndustrialCode() + "」");
            }
            sysIndProdTaskMapper.updateDataTypeByParam(old.getParamId(), param.getDataType());
        }

        sysIndParamMapper.update(param);
        writeEditLogs(old, param);
        return AjaxResult.success();
    }

    /** 逐字段比对写日志，只记真正变化的列 */
    private void writeEditLogs(SysIndParam old, SysIndParam upd)
    {
        Map<String, String[]> fields = new LinkedHashMap<>();
        fields.put("chipModel", new String[] {"芯片型号", old.getChipModel(), upd.getChipModel()});
        fields.put("dataType", new String[] {"数据类型", old.getDataType(), upd.getDataType()});
        fields.put("reqFileName", new String[] {"项目需求表名称", old.getReqFileName(), upd.getReqFileName()});
        fields.put("specName", new String[] {"生产规范名称", old.getSpecName(), upd.getSpecName()});
        fields.put("industrialCode", new String[] {"工业化编号", old.getIndustrialCode(), upd.getIndustrialCode()});

        String operUser = SecurityUtils.getUsername();
        for (Map.Entry<String, String[]> e : fields.entrySet())
        {
            String[] f = e.getValue();
            String before = f[1] == null ? "" : f[1];
            String after = f[2] == null ? "" : f[2];
            // 未传的字段（null）视为不修改，不产生日志
            if (f[2] == null || before.equals(after))
            {
                continue;
            }
            SysIndParamLog entry = new SysIndParamLog();
            entry.setLogId(newId());
            entry.setParamId(old.getParamId());
            entry.setIndustrialCode(upd.getIndustrialCode() == null ? old.getIndustrialCode() : upd.getIndustrialCode());
            entry.setChangeType("edit");
            entry.setFieldName(f[0]);
            entry.setOldValue(before);
            entry.setNewValue(after);
            entry.setOperBy(operUser);
            sysIndParamMapper.insertLog(entry);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult createOrder(SysIndParam param)
    {
        if (param == null)
        {
            return AjaxResult.error("参数为空");
        }
        String reqFileName = trimToNull(param.getReqFileName());
        String chipModel = trimToNull(param.getChipModel());
        String dataType = trimToNull(param.getDataType());
        String code = trimToNull(param.getIndustrialCode());
        String fileId = trimToNull(param.getFileId());
        String versionId = trimToNull(param.getVersionId());
        String comboId = trimToNull(param.getComboId());
        // 按组合挂单：组合没有单一版本，用组合标签当需求表名
        if (comboId != null)
        {
            com.ruoyi.file.domain.SysReqCombo combo = sysReqComboMapper.selectComboById(comboId);
            if (combo == null || "1".equals(combo.getDelFlag()))
            {
                return AjaxResult.error("需求组合不存在");
            }
            if ("0".equals(combo.getStatus()))
            {
                return AjaxResult.error("该组合尚未派到工业化组");
            }
            if ("1".equals(combo.getCloseFlag()))
            {
                return AjaxResult.error("该组合在工业化组的派发已终止");
            }
            if (reqFileName == null)
            {
                reqFileName = trimToNull(combo.getComboLabel());
            }
        }
        if (comboId == null && versionId == null)
        {
            return AjaxResult.error("请选择需求表版本");
        }
        if (reqFileName == null)
        {
            return AjaxResult.error("请填写需求表名称");
        }
        // 组合标签由多张表名拼接，可能超过列宽 nvarchar(1000)
        if (reqFileName.length() > 1000)
        {
            reqFileName = reqFileName.substring(0, 1000);
        }
        if (chipModel == null)
        {
            return AjaxResult.error("请选择模块");
        }
        if (dataType == null)
        {
            return AjaxResult.error("请选择数据类型");
        }
        if (!"正式数据".equals(dataType) && !"测试数据".equals(dataType) && !"无数据".equals(dataType))
        {
            return AjaxResult.error("数据类型只能是正式数据 / 测试数据 / 无数据");
        }
        if (code == null)
        {
            return AjaxResult.error("请填写工业化编号");
        }
        if (sysIndModuleMapper.countEnabledByCode(chipModel) <= 0)
        {
            return AjaxResult.error("模块未维护或已停用：" + chipModel);
        }
        SysIndParam dup = sysIndParamMapper.selectByCode(code);
        if (dup != null)
        {
            return AjaxResult.error("工业化编号「" + code + "」已存在");
        }
        // 三要素查重：需求表版本（或组合）+ 模块 + 数据类型，三者全部重合才算重复
        SysIndParam dupTriple = sysIndParamMapper.selectByTriple(
                comboId == null ? fileId : null,
                comboId == null ? versionId : null,
                comboId, chipModel, dataType, null);
        if (dupTriple != null)
        {
            return AjaxResult.error("该需求表 / 模块 / 数据类型 已建单「"
                    + dupTriple.getIndustrialCode() + "」");
        }
        // 该版本没派到本组时建出来的单无工序可派、也结不了单
        if (comboId == null)
        {
            java.util.Map<String, Object> grpAssign = findGroupAssign(fileId, versionId);
            if (grpAssign == null)
            {
                return AjaxResult.error("该需求表版本尚未派到工业化组");
            }
            if ("1".equals(grpAssign.get("closeFlag")))
            {
                return AjaxResult.error("该版本在工业化组的派发已终止");
            }
        }

        param.setParamId(newId());
        param.setReqFileName(reqFileName);
        param.setChipModel(chipModel);
        param.setDataType(dataType);
        param.setIndustrialCode(code);
        param.setComboId(comboId);
        param.setFileId(comboId == null ? fileId : null);
        param.setVersionId(comboId == null ? versionId : null);
        // spec_name 参与五要素唯一键，不能为 null
        param.setSpecName("");
        param.setImportBatch(null);
        param.setImportWarn(null);
        param.setCreateBy(SecurityUtils.getUsername());
        sysIndParamMapper.insert(param);
        writeOrderLog(param.getParamId(), code, "create", "工业化单", "",
                chipModel + " / " + dataType + " / " + (comboId == null ? versionId : "组合:" + comboId));
        return AjaxResult.success(param);
    }

    @Override
    public List<SysIndParam> selectSleeping(SysIndParam query)
    {
        SysIndParam q = query == null ? new SysIndParam() : query;
        q.setStatus("1");
        return sysIndParamMapper.selectList(q);
    }

    @Override
    public SysIndParam selectByAssign(String assignId, String fileId)
    {
        if (StringUtils.isEmpty(fileId))
        {
            return null;
        }
        com.ruoyi.file.domain.SysIndProdTask bind =
                sysIndProdTaskMapper.selectByAssignAndFile(assignId, fileId);
        return bind == null ? null : sysIndParamMapper.selectById(bind.getParamId());
    }

    @Override
    public SysIndParam selectByVersion(String fileId, String versionId)
    {
        if (StringUtils.isEmpty(versionId))
        {
            return null;
        }
        return sysIndParamMapper.selectByVersion(fileId, versionId, null);
    }

    @Override
    public SysIndParam selectByCombo(String comboId)
    {
        if (StringUtils.isEmpty(comboId))
        {
            return null;
        }
        return sysIndParamMapper.selectByCombo(comboId, null);
    }

    @Override
    public List<SysIndParam> selectUnbound(String keyword)
    {
        return sysIndParamMapper.selectUnbound(keyword);
    }

    /**
     * 建议单号：15 位 = 前缀(2) + 预留 0(1) + 模块编码(8) + 模块内序号(4)。
     * 序号取该模块已用的最大值 + 1，历史兼容 14 位单号。
     */
    @Override
    public String suggestCode(String chipModel, String dataType)
    {
        String prefix = codePrefixOf(dataType);
        if (prefix == null || StringUtils.isEmpty(chipModel))
        {
            return null;
        }
        SysIndModule module = sysIndModuleMapper.selectByCode(chipModel);
        if (module == null)
        {
            return null;
        }
        String hex = ensureCodeHex(module);
        if (StringUtils.isEmpty(hex))
        {
            return null;
        }
        Integer max = sysIndParamMapper.selectMaxTailByCodeHex(hex);
        // 历史序号从 1001 起，新模块也从这里起步，与历史风格一致
        int next = max == null ? 1001 : max + 1;
        if (next > 9999)
        {
            return null;
        }
        return prefix + "0" + hex + String.format("%04d", next);
    }

    /**
     * 取模块的 8 位编码；没有就分配一个未占用的并回写模块表。
     * 模块管理页新增的模块不会手工填编码，这里兵底。
     */
    private String ensureCodeHex(SysIndModule module)
    {
        String hex = module.getCodeHex() == null ? null : module.getCodeHex().trim();
        if (StringUtils.isNotEmpty(hex))
        {
            return hex;
        }
        for (int i = 1; i <= 999999; i++)
        {
            String candidate = String.format("%08X", i);
            if (sysIndModuleMapper.countByCodeHex(candidate) > 0
                    || sysIndParamMapper.countByCodeHexInOrders(candidate) > 0)
            {
                continue;
            }
            SysIndModule upd = new SysIndModule();
            upd.setModuleId(module.getModuleId());
            upd.setCodeHex(candidate);
            upd.setUpdateBy(SecurityUtils.getUsername());
            sysIndModuleMapper.update(upd);
            return candidate;
        }
        return null;
    }

    /** 数据类型对应单号前缀：无数据 0A / 测试数据 0D / 正式数据 0B */
    private String codePrefixOf(String dataType)
    {
        if ("无数据".equals(dataType))
        {
            return "0A";
        }
        if ("测试数据".equals(dataType))
        {
            return "0D";
        }
        if ("正式数据".equals(dataType))
        {
            return "0B";
        }
        return null;
    }

    @Override
    public List<SysIndParam> selectUnfinishedOrders()
    {
        List<SysIndParam> rows = new ArrayList<>(sysIndParamMapper.selectPendingOrders());
        rows.addAll(sysIndParamMapper.selectUnfinishedOrders());
        return rows;
    }

    @Override
    public List<SysIndParam> selectBound(String keyword, String fileId)
    {
        return sysIndParamMapper.selectBound(keyword, fileId);
    }

    @Override
    public java.util.Map<String, Object> findGroupAssign(String fileId, String versionId)
    {
        if (StringUtils.isEmpty(fileId) || StringUtils.isEmpty(versionId))
        {
            return null;
        }
        com.ruoyi.file.domain.FileAssign q = new com.ruoyi.file.domain.FileAssign();
        q.setFileId(fileId);
        q.setVersionId(versionId);
        q.setGroupCode("industrial");
        com.ruoyi.file.domain.FileAssign a = fileAssignMapper.selectLatestGroupAssign(q);
        if (a == null)
        {
            return null;
        }
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("assignId", a.getAssignId());
        m.put("closeFlag", a.getCloseFlag());
        m.put("closeRemark", a.getCloseRemark());
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult bindOrder(String paramId, String fileId, String versionId, List<Long> taskIds)
    {
        SysIndParam order = StringUtils.isEmpty(paramId) ? null : sysIndParamMapper.selectById(paramId);
        if (order == null || "1".equals(order.getDelFlag()))
        {
            return AjaxResult.error("工业化单不存在");
        }
        if (StringUtils.isEmpty(versionId))
        {
            return AjaxResult.error("请选择需求表版本");
        }
        // 三要素查重：该版本下已有同模块、同数据类型的单才拦
        SysIndParam onTriple = sysIndParamMapper.selectByTriple(
                fileId, versionId, null, order.getChipModel(), order.getDataType(), paramId);
        if (onTriple != null)
        {
            return AjaxResult.error("该需求表 / 模块 / 数据类型 已挂单「"
                    + onTriple.getIndustrialCode() + "」");
        }
        String user = SecurityUtils.getUsername();
        sysIndParamMapper.updateBind(paramId, fileId, versionId, user);

        /* 未点名任务时，只有该版本就这一张单才自动收拢未挂单任务 */
        java.util.List<Long> targets = taskIds;
        if (targets == null || targets.isEmpty())
        {
            if (sysIndParamMapper.countByVersion(fileId, versionId, paramId) == 0)
            {
                targets = sysIndProdTaskMapper.selectUnboundIndustrialTasks(fileId, versionId);
            }
        }
        int bound = 0;
        if (targets != null)
        {
            for (Long tid : targets)
            {
                if (tid == null || sysIndProdTaskMapper.countByTaskId(tid) > 0)
                {
                    continue;
                }
                com.ruoyi.file.domain.SysIndProdTask row = new com.ruoyi.file.domain.SysIndProdTask();
                row.setId(newId());
                row.setParamId(paramId);
                row.setTaskId(tid);
                row.setDataType(order.getDataType());
                row.setCreateBy(user);
                sysIndProdTaskMapper.insert(row);
                bound++;
            }
        }
        writeOrderLog(paramId, order.getIndustrialCode(), "bind", "需求表版本",
                StringUtils.isEmpty(order.getVersionId()) ? "(未绑定)" : order.getVersionId(),
                versionId + (bound > 0 ? "（挂任务 " + bound + " 条）" : ""));
        return AjaxResult.success("已挂单" + (bound > 0 ? "，绑定任务 " + bound + " 条" : ""));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult sleepOrder(String paramId)
    {
        SysIndParam old = StringUtils.isEmpty(paramId) ? null : sysIndParamMapper.selectById(paramId);
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("工业化单不存在");
        }
        if ("1".equals(old.getStatus()))
        {
            return AjaxResult.error("该单已休眠");
        }
        if (sysIndParamMapper.countChecklistUploaded(paramId) <= 0)
        {
            return AjaxResult.error("检查表未上传，不能休眠");
        }
        String user = SecurityUtils.getUsername();
        sysIndParamMapper.updateSleepState(paramId, "1", user, user);
        writeOrderLog(paramId, old.getIndustrialCode(), "sleep", "状态", "正常", "休眠");
        return AjaxResult.success("已休眠");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult wakeOrder(String paramId)
    {
        SysIndParam old = StringUtils.isEmpty(paramId) ? null : sysIndParamMapper.selectById(paramId);
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("工业化单不存在");
        }
        if (!"1".equals(old.getStatus()))
        {
            return AjaxResult.error("该单未休眠");
        }
        sysIndParamMapper.updateSleepState(paramId, "0", null, SecurityUtils.getUsername());
        writeOrderLog(paramId, old.getIndustrialCode(), "wake", "状态", "休眠", "正常");
        return AjaxResult.success("已重启");
    }

    @Override
    public AjaxResult deleteParam(String paramId)
    {
        SysIndParam old = sysIndParamMapper.selectById(paramId);
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("参数不存在");
        }
        if (sysIndProdTaskMapper.countOpenTaskByParam(paramId) > 0)
        {
            return AjaxResult.error("该单还有未结单任务，不能删除");
        }
        sysIndParamMapper.softDelete(paramId, SecurityUtils.getUsername());
        return AjaxResult.success();
    }

    /* ================================================================
       Excel 解析
       ================================================================ */

    /** 解析结果：预览与导入共用 */
    private static class Parsed
    {
        /** 文件内容指纹，用于防重复导入 */
        String fileHash;
        List<String> errors = new ArrayList<>();
        List<String> mappedColumns = new ArrayList<>();
        List<String> ignoredColumns = new ArrayList<>();
        Map<String, Integer> warnSummary = new LinkedHashMap<>();
        List<SysIndParam> rows = new ArrayList<>();
        /** 工业化编号为空、将被剔除的行数 */
        int droppedRows;
        List<Map<String, Object>> sample = new ArrayList<>();

        /** 列索引 → 字段名，未识别的列为 null */
        String[] fieldByIndex;
    }

    private Parsed parse(MultipartFile file) throws Exception
    {
        Parsed p = new Parsed();
        if (file == null || file.isEmpty())
        {
            p.errors.add("请选择要导入的文件");
            return p;
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls"))
        {
            p.errors.add("只支持 .xlsx / .xls 文件");
            return p;
        }

        DataFormatter fmt = new DataFormatter();
        byte[] bytes = file.getBytes();
        p.fileHash = sha256(bytes);
        try (InputStream is = new ByteArrayInputStream(bytes);
             Workbook wb = WorkbookFactory.create(is))
        {
            if (wb.getNumberOfSheets() == 0)
            {
                p.errors.add("文件没有工作表");
                return p;
            }
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(sheet.getFirstRowNum());
            if (header == null)
            {
                p.errors.add("表头行为空");
                return p;
            }

            int lastCol = header.getLastCellNum();
            p.fieldByIndex = new String[Math.max(lastCol, 0)];
            boolean hasCodeCol = false;
            for (int i = 0; i < lastCol; i++)
            {
                String raw = cellText(header.getCell(i), fmt);
                String key = raw.replaceAll("\\s+", "").toLowerCase();
                if (key.isEmpty())
                {
                    continue;
                }
                String field = HEADER_MAP.get(key);
                if (field == null)
                {
                    // 未识别的列（客户、年份、卡种等 8 列）直接忽略，不报错
                    p.ignoredColumns.add(raw);
                    continue;
                }
                // 同名列只认第一个，避免后面的覆盖前面的
                boolean taken = false;
                for (String f : p.fieldByIndex)
                {
                    if (field.equals(f))
                    {
                        taken = true;
                        break;
                    }
                }
                if (taken)
                {
                    p.ignoredColumns.add(raw + "（重复列）");
                    continue;
                }
                p.fieldByIndex[i] = field;
                p.mappedColumns.add(raw + " → " + field);
                if ("industrialCode".equals(field))
                {
                    hasCodeCol = true;
                }
            }
            if (!hasCodeCol)
            {
                p.errors.add("表头缺少「" + HEADER_CODE + "」列，无法导入");
                return p;
            }

            int firstDataRow = header.getRowNum() + 1;
            int lastRow = sheet.getLastRowNum();
            int dataRows = 0;
            for (int r = firstDataRow; r <= lastRow; r++)
            {
                Row row = sheet.getRow(r);
                if (row == null)
                {
                    continue;
                }
                SysIndParam param = buildParam(row, p, fmt);
                if (param == null)
                {
                    continue;
                }
                dataRows++;
                if (dataRows > MAX_ROWS)
                {
                    p.errors.add("数据行超过上限 " + MAX_ROWS + " 行，请分批导入");
                    return p;
                }
                p.rows.add(param);
                if (trimToNull(param.getIndustrialCode()) == null)
                {
                    p.droppedRows++;
                }
                if (p.sample.size() < 5)
                {
                    p.sample.add(toSample(param));
                }
            }
        }
        return p;
    }

    /** 整行为空返回 null；否则按映射取值并做校验与截断 */
    private SysIndParam buildParam(Row row, Parsed p, DataFormatter fmt)
    {
        String[] v = new String[p.fieldByIndex.length];
        boolean blank = true;
        for (int i = 0; i < p.fieldByIndex.length; i++)
        {
            if (p.fieldByIndex[i] == null)
            {
                continue;
            }
            v[i] = cellText(row.getCell(i), fmt);
            if (!v[i].isEmpty())
            {
                blank = false;
            }
        }
        if (blank)
        {
            return null;
        }

        SysIndParam param = new SysIndParam();
        List<String> warns = new ArrayList<>();
        for (int i = 0; i < p.fieldByIndex.length; i++)
        {
            String field = p.fieldByIndex[i];
            if (field == null)
            {
                continue;
            }
            String raw = v[i] == null ? "" : v[i];
            String cut = cutWithWarn(raw, maxLenOf(field), fieldLabel(field), warns);
            setField(param, field, cut);
        }

        // spec_name 参与唯一键，空值统一转空串
        if (param.getSpecName() == null)
        {
            param.setSpecName("");
        }

        // 编号格式：只警告不拒绝（历史数据 178 行非标准，7 行非十六进制）
        String code = trimToNull(param.getIndustrialCode());
        if (code != null)
        {
            if (!code.matches("[0-9A-Fa-f]+"))
            {
                warns.add("编号非十六进制");
            }
            else if (code.length() != CODE_STD_LEN)
            {
                warns.add("编号长度" + code.length() + "位");
            }
        }

        String dt = trimToNull(param.getDataType());
        if (dt != null && !DATA_TYPES.contains(dt))
        {
            warns.add("数据类型异常:" + dt);
        }

        if (!warns.isEmpty())
        {
            // 去重后拼接，同一行同一类问题不重复计数
            List<String> uniq = new ArrayList<>(new java.util.LinkedHashSet<>(warns));
            param.setImportWarn(String.join("；", uniq));
            for (String w : uniq)
            {
                // 统计按类别归并，具体值只留前若干条，避免摘要过长
                String key = w.contains(":") ? w.substring(0, w.indexOf(':')) : w;
                p.warnSummary.merge(key, 1, Integer::sum);
            }
        }
        return param;
    }

    private String cellText(Cell cell, DataFormatter fmt)
    {
        if (cell == null)
        {
            return "";
        }
        return fmt.formatCellValue(cell).replace('\u00A0', ' ').trim();
    }

    private static String trimToNull(String s)
    {
        if (s == null)
        {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * 工单操作日志：一条变更一行。
     * change_type：create 建单 / bind 挂单 / assign 派发 / rework 返工 / sleep 休眠 / wake 重启
     */
    private void writeOrderLog(String paramId, String industrialCode, String changeType,
                               String fieldName, String oldValue, String newValue)
    {
        SysIndParamLog entry = new SysIndParamLog();
        entry.setLogId(newId());
        entry.setParamId(paramId);
        entry.setIndustrialCode(industrialCode);
        entry.setChangeType(changeType);
        entry.setFieldName(fieldName);
        entry.setOldValue(oldValue == null ? "" : oldValue);
        entry.setNewValue(newValue == null ? "" : newValue);
        entry.setOperBy(SecurityUtils.getUsername());
        sysIndParamMapper.insertLog(entry);
    }

    private static String newId()
    {
        return String.valueOf(IdUtil.getSnowflake().nextId());
    }

    /** 文件内容 SHA-256，用作导入幂等键 */
    private static String sha256(byte[] bytes) throws Exception
    {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(bytes);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : d)
        {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /** 按列宽截断，超长记一条警告 */
    private String cutWithWarn(String raw, int max, String label, List<String> warns)
    {
        if (raw == null)
        {
            return null;
        }
        if (raw.length() <= max)
        {
            return raw;
        }
        warns.add(label + "超长已截断");
        return raw.substring(0, max);
    }

    private static int maxLenOf(String field)
    {
        switch (field)
        {
            case "chipModel":       return 100;
            case "dataType":        return 20;
            case "reqFileName":     return 500;
            case "specName":        return 500;
            case "industrialCode":  return 50;
            default:                return 500;
        }
    }

    private static String fieldLabel(String field)
    {
        switch (field)
        {
            case "chipModel":       return "芯片型号";
            case "dataType":        return "数据类型";
            case "reqFileName":     return "项目需求表名称";
            case "specName":        return "生产规范名称";
            case "industrialCode":  return "工业化编号";
            default:                return field;
        }
    }

    private void setField(SysIndParam p, String field, String value)
    {
        switch (field)
        {
            case "chipModel":       p.setChipModel(value); break;
            case "dataType":        p.setDataType(value); break;
            case "reqFileName":     p.setReqFileName(value); break;
            case "specName":        p.setSpecName(value); break;
            case "industrialCode":  p.setIndustrialCode(value); break;
            default: break;
        }
    }

    private Map<String, Object> toSample(SysIndParam p)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("industrialCode", p.getIndustrialCode());
        m.put("chipModel", p.getChipModel());
        m.put("dataType", p.getDataType());
        m.put("reqFileName", p.getReqFileName());
        m.put("specName", p.getSpecName());
        m.put("importWarn", p.getImportWarn());
        return m;
    }
}
