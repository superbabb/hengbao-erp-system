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
import com.ruoyi.file.mapper.SysIndParamMapper;
import com.ruoyi.file.service.ISysIndParamService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 工业化参数总表 Service 实现
 *
 * @author ruoyi
 */
@Service
public class SysIndParamServiceImpl implements ISysIndParamService
{
    private static final Logger log = LoggerFactory.getLogger(SysIndParamServiceImpl.class);

    /** 一次导入的行数上限 */
    private static final int MAX_ROWS = 20000;

    /** 工业化编号列的表头，缺这一列直接拒绝导入 */
    private static final String HEADER_CODE = "工业化编号";

    /** 编号标准长度，非 14 位只警告不拒绝 */
    private static final int CODE_STD_LEN = 14;

    private static final List<String> DATA_TYPES = java.util.Arrays.asList("正式数据", "测试数据", "无数据");
    private static final List<String> PROJECT_TYPES = java.util.Arrays.asList("成品卡", "半成品卡");

    /**
     * 表头名 → 字段名。同时支持标准名与常见别名；
     * 匹配时先做去空格小写，故别名也用小写。
     */
    private static final Map<String, String> HEADER_MAP = new HashMap<>();
    static
    {
        HEADER_MAP.put("数据来源年份", "sourceYear");
        HEADER_MAP.put("年份", "sourceYear");
        HEADER_MAP.put("来源年份", "sourceYear");
        HEADER_MAP.put("客户名称", "customerName");
        HEADER_MAP.put("客户", "customerName");
        HEADER_MAP.put("客户名", "customerName");
        HEADER_MAP.put("客户产品名称", "customerProduct");
        HEADER_MAP.put("产品名称", "customerProduct");
        HEADER_MAP.put("客户产品", "customerProduct");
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
        HEADER_MAP.put("卡种类型", "cardType");
        HEADER_MAP.put("卡种", "cardType");
        HEADER_MAP.put("卡类型", "cardType");
        HEADER_MAP.put("pboc2.0/3.0", "pbocType");
        HEADER_MAP.put("pboc", "pbocType");
        HEADER_MAP.put("pboc标准", "pbocType");
        HEADER_MAP.put("联名应用", "jointApp");
        HEADER_MAP.put("联名", "jointApp");
        HEADER_MAP.put("项目类型", "projectType");
        HEADER_MAP.put("芯片个人化工艺", "chipCraft");
        HEADER_MAP.put("个人化工艺", "chipCraft");
    }

    @Autowired
    private SysIndParamMapper sysIndParamMapper;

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

    @Override
    public int countBlank()
    {
        return sysIndParamMapper.countBlank();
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

            String code = trimToNull(row.getIndustrialCode());
            if (code != null)
            {
                SysIndParam existing = sysIndParamMapper.selectByCode(code);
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
            else
            {
                // 空编号是真实的未分号记录（同一产品可有多条），必须逐行保留，
                // 不能按三要素合并 —— 重复导入由文件指纹拦。
                row.setParamId(newId());
                sysIndParamMapper.insert(row);
                inserted++;
            }
        }

        // 导入只记批次，不逐字段记日志：2213 行逐字段会淹没有效信息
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

        // 编号改动要判重：唯一索引兜底，但先给出可读提示
        String newCode = trimToNull(param.getIndustrialCode());
        if (newCode != null && !newCode.equals(old.getIndustrialCode()))
        {
            SysIndParam dup = sysIndParamMapper.selectByCode(newCode);
            if (dup != null && !dup.getParamId().equals(old.getParamId()))
            {
                return AjaxResult.error("工业化编号「" + newCode + "」已被其他记录占用");
            }
        }

        sysIndParamMapper.update(param);
        writeEditLogs(old, param);
        return AjaxResult.success();
    }

    /** 逐字段比对写日志，只记真正变化的列 */
    private void writeEditLogs(SysIndParam old, SysIndParam upd)
    {
        Map<String, String[]> fields = new LinkedHashMap<>();
        fields.put("industrialCode", new String[] {"工业化编号", old.getIndustrialCode(), upd.getIndustrialCode()});
        fields.put("specName", new String[] {"生产规范名称", old.getSpecName(), upd.getSpecName()});
        fields.put("customerName", new String[] {"客户名称", old.getCustomerName(), upd.getCustomerName()});
        fields.put("customerProduct", new String[] {"客户产品名称", old.getCustomerProduct(), upd.getCustomerProduct()});
        fields.put("chipModel", new String[] {"芯片型号", old.getChipModel(), upd.getChipModel()});
        fields.put("dataType", new String[] {"数据类型", old.getDataType(), upd.getDataType()});
        fields.put("reqFileName", new String[] {"项目需求表名称", old.getReqFileName(), upd.getReqFileName()});
        fields.put("cardType", new String[] {"卡种类型", old.getCardType(), upd.getCardType()});
        fields.put("pbocType", new String[] {"PBOC", old.getPbocType(), upd.getPbocType()});
        fields.put("jointApp", new String[] {"联名应用", old.getJointApp(), upd.getJointApp()});
        fields.put("projectType", new String[] {"项目类型", old.getProjectType(), upd.getProjectType()});
        fields.put("chipCraft", new String[] {"芯片个人化工艺", old.getChipCraft(), upd.getChipCraft()});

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
    public AjaxResult deleteParam(String paramId)
    {
        SysIndParam old = sysIndParamMapper.selectById(paramId);
        if (old == null || "1".equals(old.getDelFlag()))
        {
            return AjaxResult.error("参数不存在");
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
        String pt = trimToNull(param.getProjectType());
        if (pt != null && !PROJECT_TYPES.contains(pt))
        {
            warns.add("项目类型异常:" + pt);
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
            case "sourceYear":      return 20;
            case "customerName":    return 200;
            case "customerProduct": return 300;
            case "chipModel":       return 100;
            case "dataType":        return 20;
            case "reqFileName":     return 500;
            case "specName":        return 500;
            case "industrialCode":  return 50;
            case "cardType":        return 100;
            case "pbocType":        return 50;
            case "jointApp":        return 200;
            case "projectType":     return 50;
            case "chipCraft":       return 300;
            default:                return 500;
        }
    }

    private static String fieldLabel(String field)
    {
        switch (field)
        {
            case "sourceYear":      return "年份";
            case "customerName":    return "客户名称";
            case "customerProduct": return "客户产品名称";
            case "chipModel":       return "芯片型号";
            case "dataType":        return "数据类型";
            case "reqFileName":     return "项目需求表名称";
            case "specName":        return "生产规范名称";
            case "industrialCode":  return "工业化编号";
            case "cardType":        return "卡种类型";
            case "pbocType":        return "PBOC";
            case "jointApp":        return "联名应用";
            case "projectType":     return "项目类型";
            case "chipCraft":       return "芯片个人化工艺";
            default:                return field;
        }
    }
    private void setField(SysIndParam p, String field, String value)
    {
        switch (field)
        {
            case "sourceYear":      p.setSourceYear(value); break;
            case "customerName":    p.setCustomerName(value); break;
            case "customerProduct": p.setCustomerProduct(value); break;
            case "chipModel":       p.setChipModel(value); break;
            case "dataType":        p.setDataType(value); break;
            case "reqFileName":     p.setReqFileName(value); break;
            case "specName":        p.setSpecName(value); break;
            case "industrialCode":  p.setIndustrialCode(value); break;
            case "cardType":        p.setCardType(value); break;
            case "pbocType":        p.setPbocType(value); break;
            case "jointApp":        p.setJointApp(value); break;
            case "projectType":     p.setProjectType(value); break;
            case "chipCraft":       p.setChipCraft(value); break;
            default: break;
        }
    }

    private Map<String, Object> toSample(SysIndParam p)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("industrialCode", p.getIndustrialCode());
        m.put("customerName", p.getCustomerName());
        m.put("chipModel", p.getChipModel());
        m.put("dataType", p.getDataType());
        m.put("reqFileName", p.getReqFileName());
        m.put("projectType", p.getProjectType());
        m.put("importWarn", p.getImportWarn());
        return m;
    }
}
