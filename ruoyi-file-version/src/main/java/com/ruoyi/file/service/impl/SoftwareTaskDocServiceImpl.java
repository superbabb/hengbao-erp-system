package com.ruoyi.file.service.impl;

import com.deepoove.poi.XWPFTemplate;
import com.deepoove.poi.config.Configure;
import com.deepoove.poi.policy.RenderPolicy;
import com.deepoove.poi.plugin.table.LoopRowTableRenderPolicy;
import com.deepoove.poi.template.ElementTemplate;
import com.deepoove.poi.template.run.RunTemplate;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.config.SoftwareTaskTemplateProperties;
import com.ruoyi.file.domain.FileRequirementItem;
import com.ruoyi.file.service.ISoftwareTaskDocService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSym;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 软件开发任务文档生成实现（poi-tl 模板引擎）。
 * <p>
 * 模板固定从运行目录下的 template 文件夹读取，文件名由配置指定。
 * 两份模板的占位符结构：
 * <ul>
 *   <li>指示书：值格内 {@code {{字段名}}}，如 {@code {{programName}}}</li>
 *   <li>需求列表：头部同指示书；数据区由一个标记行 {@code {{items}}} + 一行模板行
 *       {@code [seqNo]} / {@code [desc]} 组成，行数按数据条数自动伸缩</li>
 * </ul>
 * 任务类型是 Wingdings 方框（{@code w:sym}），poi-tl 无法替换，
 * 渲染后再用 POI 单独切换符号。
 */
@Service
@Slf4j
public class SoftwareTaskDocServiceImpl implements ISoftwareTaskDocService
{
    /*
     * 任务类型方框是 Wingdings 符号（w:sym），不是普通字符：
     *   F0A8 = 空心方框 □
     *   00FE = 带钩方框 ☑
     * 打勾时只换这两个符号，不动周围文字（中英文均保留）。
     */
    private static final String SYM_FONT = "Wingdings";
    private static final byte[] SYM_EMPTY = new byte[] { (byte) 0xF0, (byte) 0xA8 };
    private static final byte[] SYM_CHECKED = new byte[] { (byte) 0x00, (byte) 0xFE };

    /** 需求列表的循环变量名 */
    private static final String ITEMS = "items";

    /**
     * 需求列表的最少行数。
     * 实际需求不足时用空白行补足，方便现场在打印稿上手写补充。
     */
    private static final int MIN_REQUIREMENT_ROWS = 10;

    @Autowired
    private SoftwareTaskTemplateProperties templateProperties;

    @Override
    public Map<String, String> generateForTask(String taskNo, boolean isUpgrade, String projectName,
                                               Date releaseTime, Date expectFinishTime,
                                               List<FileRequirementItem> items, String targetDir)
    {
        Map<String, String> out = new LinkedHashMap<>();
        File dir = new File(targetDir);
        if (!dir.exists() && !dir.mkdirs())
        {
            log.warn("[SoftwareTask] 输出目录创建失败：{}", targetDir);
            return out;
        }

        String stamp = new SimpleDateFormat("yyyyMMddHHmmss").format(new Date());
        String base = StringUtils.isNotEmpty(taskNo) ? taskNo : "TASK";
        // 去掉文件名里不允许的字符
        base = base.replaceAll("[\\\\/:*?\"<>|]", "_");

        out.put("instruction", buildInstruction(taskNo, isUpgrade, projectName, releaseTime,
                expectFinishTime, dir, base + "-软件开发任务指示书-" + stamp + ".docx"));
        out.put("requirements", buildRequirements(taskNo, isUpgrade, projectName, items,
                dir, base + "-软件开发任务需求列表-" + stamp + ".docx"));
        return out;
    }

    /* ================================================================
       模板定位
       ================================================================ */

    /** 运行目录下的 template 文件夹 */
    private File templateDir()
    {
        return new File(System.getProperty("user.dir"), "template");
    }

    /**
     * 解析模板文件。未配置或文件不存在时记 warn 并返回 null。
     */
    private File resolveTemplate(String fileName, String kind)
    {
        if (StringUtils.isEmpty(fileName))
        {
            log.warn("[SoftwareTask] 未配置{}模板文件名（template.{}），跳过生成", kind, kind);
            return null;
        }
        File f = new File(templateDir(), fileName);
        if (!f.exists() || !f.isFile())
        {
            log.warn("[SoftwareTask] 未找到{}模板：{}", kind, f.getAbsolutePath());
            return null;
        }
        return f;
    }

    /* ================================================================
       任务指示书
       ================================================================ */

    private String buildInstruction(String taskNo, boolean isUpgrade, String projectName,
                                    Date releaseTime, Date expectFinishTime, File dir, String fileName)
    {
        File tplFile = resolveTemplate(templateProperties.getInstruction(), "Instruction");
        if (tplFile == null)
        {
            return null;
        }
        File outFile = new File(dir, fileName);
        try
        {
            try (XWPFTemplate template = XWPFTemplate.compile(tplFile)
                    .render(instructionData(taskNo, projectName, releaseTime, expectFinishTime)))
            {
                template.writeToFile(outFile.getAbsolutePath());
            }
            // 方框是 w:sym，poi-tl 换不了，渲染后单独处理
            applyTaskTypeSymbols(outFile, isUpgrade ? "upgrade" : "new");

            log.info("[SoftwareTask] 指示书已生成：{}", outFile.getAbsolutePath());
            return outFile.getAbsolutePath();
        }
        catch (Exception e)
        {
            log.warn("[SoftwareTask] 指示书生成失败", e);
            return null;
        }
    }

    /**
     * 指示书的渲染数据。
     * 本次分派只确定编号、类型、程序名与时间；其余人名字段与项目编号置空（待手填）。
     * 任务下达时间取任务创建时间，不能用当前时间——否则回打历史任务时
     * 指示书上的下达日期会变成打印当天。
     */
    private Map<String, Object> instructionData(String taskNo, String projectName, Date releaseTime,
                                                Date expectFinishTime)
    {
        Map<String, Object> data = new HashMap<>();
        data.put("taskNo", nvl(taskNo));
        // 程序名称即项目名称
        data.put("programName", nvl(projectName));
        data.put("releaseTime", releaseTime == null ? ""
                : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(releaseTime));
        data.put("expectFinishTime", expectFinishTime == null ? ""
                : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(expectFinishTime));
        data.put("applicant", "");
        data.put("requirementDesc", "");
        data.put("developer", "");
        data.put("tester", "");
        // 项目编号本次分派不填
        data.put("projectNo", "");
        data.put("remark", "");
        return data;
    }

    /* ================================================================
       需求列表
       ================================================================ */

    private String buildRequirements(String taskNo, boolean isUpgrade, String projectName,
                                     List<FileRequirementItem> reqItems, File dir, String fileName)
    {
        File tplFile = resolveTemplate(templateProperties.getRequirements(), "Requirements");
        if (tplFile == null)
        {
            return null;
        }
        File outFile = new File(dir, fileName);
        try
        {
            /*
             * 序号重新从 1 编排：各需求表的 seqNo 互相独立，直接合并会重复。
             */
            List<Map<String, Object>> items = new ArrayList<>();
            int no = 0;
            if (reqItems != null)
            {
                for (FileRequirementItem it : reqItems)
                {
                    if (it == null || it.getContent() == null || it.getContent().trim().isEmpty())
                    {
                        continue;
                    }
                    no++;
                    Map<String, Object> m = new HashMap<>();
                    m.put("seqNo", String.valueOf(no));
                    m.put("desc", it.getContent().trim());
                    items.add(m);
                }
            }
            int realCount = items.size();
            /*
             * 至少铺 10 行，与原始手工模板一致（10 个空表格行、两列：序号 + 描述）。
             *
             * 关键：**空白行不写序号**。原始模板里那 10 个空行的序号列是空的，
             * 现场打印后可自行编号；只有填了需求的行才印 1、2、3…
             * 空白行的序号也印出来会让人分不清哪些是真需求。
             *
             * 需求超过 10 条时不补，全部按实际条数渲染（行数自动向下延伸）。
             */
            while (items.size() < MIN_REQUIREMENT_ROWS)
            {
                Map<String, Object> m = new HashMap<>();
                m.put("seqNo", "");
                m.put("desc", "");
                items.add(m);
            }

            Map<String, Object> data = new HashMap<>();
            // 项目编号本次分派不填
            data.put("projectNo", "");
            data.put("programName", nvl(projectName));
            data.put(ITEMS, items);

            LoopRowTableRenderPolicy policy = new MarkerRowRemovingPolicy();
            Configure config = Configure.builder().bind(ITEMS, policy).build();

            try (XWPFTemplate template = XWPFTemplate.compile(tplFile, config).render(data))
            {
                template.writeToFile(outFile.getAbsolutePath());
            }
            applyTaskTypeSymbols(outFile, isUpgrade ? "upgrade" : "new");

            log.info("[SoftwareTask] 需求列表已生成：{}（{} 条需求，共 {} 行，其中空白 {} 行）",
                    outFile.getAbsolutePath(), realCount, items.size(), items.size() - realCount);
            return outFile.getAbsolutePath();
        }
        catch (Exception e)
        {
            log.warn("[SoftwareTask] 需求列表生成失败", e);
            return null;
        }
    }

    /**
     * 行循环策略：渲染完把标记行（{@code {{items}}} 所在行）删掉。
     * <p>
     * poi-tl 默认只删模板行，标记行会残留成一行空白。
     */
    private static class MarkerRowRemovingPolicy extends LoopRowTableRenderPolicy
    {
        private int markerRowIndex = -1;

        @Override
        public void render(ElementTemplate eleTemplate, Object data, XWPFTemplate template)
        {
            // 渲染前记下标记行位置，渲染后按同一索引删除
            markerRowIndex = locateMarkerRow((RunTemplate) eleTemplate);
            super.render(eleTemplate, data, template);
        }

        @Override
        protected void afterloop(XWPFTable table, Object data)
        {
            if (markerRowIndex >= 0 && markerRowIndex < table.getRows().size())
            {
                table.removeRow(markerRowIndex);
            }
        }

        /** 从标记所在的 run 往上找所属表格行 */
        private int locateMarkerRow(RunTemplate rt)
        {
            try
            {
                XWPFRun run = rt.getRun();
                if (!(run.getParent() instanceof XWPFParagraph))
                {
                    return -1;
                }
                Object body = ((XWPFParagraph) run.getParent()).getBody();
                if (body instanceof XWPFTableCell)
                {
                    XWPFTableRow row = ((XWPFTableCell) body).getTableRow();
                    XWPFTable table = row.getTable();
                    return table.getRows().indexOf(row);
                }
            }
            catch (Exception e)
            {
                // 定位失败就不删，仅残留一行空白，不影响内容
            }
            return -1;
        }
    }

    /* ================================================================
       任务类型方框（Wingdings）
       ================================================================ */

    /** 打开已渲染的文件，切换任务类型方框后原址保存 */
    private void applyTaskTypeSymbols(File file, String taskType) throws Exception
    {
        boolean wantNew = "new".equalsIgnoreCase(taskType);
        boolean wantUpgrade = "upgrade".equalsIgnoreCase(taskType);
        if (!wantNew && !wantUpgrade)
        {
            return;
        }
        try (XWPFDocument doc = new XWPFDocument(new FileInputStream(file)))
        {
            int hit = 0;
            for (XWPFTable table : doc.getTables())
            {
                for (XWPFTableRow row : table.getRows())
                {
                    for (XWPFTableCell cell : row.getTableCells())
                    {
                        String txt = cell.getText();
                        if (txt == null || (!txt.contains("新单") && !txt.contains("升级")))
                        {
                            continue;
                        }
                        hit += switchSymbols(cell, wantNew, wantUpgrade);
                    }
                }
            }
            try (FileOutputStream fos = new FileOutputStream(file))
            {
                doc.write(fos);
            }
            if (hit == 0)
            {
                log.warn("[SoftwareTask] 未找到可切换的 Wingdings 方框，任务类型未打勾：{}", taskType);
            }
        }
    }

    /**
     * 在任务类型单元格里切换方框：
     * 每个方格归属于它后面紧跟的选项文字（“新单” 或 “升级”），不依赖符号出现顺序。
     *
     * @return 实际切换的方格数
     */
    private int switchSymbols(XWPFTableCell cell, boolean wantNew, boolean wantUpgrade)
    {
        // 跨段落收集 run，保持文档顺序
        List<XWPFRun> runs = new ArrayList<>();
        for (XWPFParagraph p : cell.getParagraphs())
        {
            runs.addAll(p.getRuns());
        }

        int hit = 0;
        for (int i = 0; i < runs.size(); i++)
        {
            CTR ctr = runs.get(i).getCTR();
            if (ctr == null || ctr.sizeOfSymArray() == 0)
            {
                continue;
            }

            // 往后找第一段非空文字，判断这个方格属于哪个选项
            String next = "";
            for (int j = i + 1; j < runs.size(); j++)
            {
                String t = runs.get(j).text();
                if (t != null && !t.trim().isEmpty())
                {
                    next = t.trim();
                    break;
                }
            }
            boolean checked;
            if (next.contains("新单"))
            {
                checked = wantNew;
            }
            else if (next.contains("升级"))
            {
                checked = wantUpgrade;
            }
            else
            {
                // 找不到归属文字（模板被改过）：不动，避免误勾
                continue;
            }

            for (int s = 0; s < ctr.sizeOfSymArray(); s++)
            {
                CTSym sym = ctr.getSymArray(s);
                sym.setFont(SYM_FONT);
                sym.setChar(checked ? SYM_CHECKED : SYM_EMPTY);
            }
            hit++;
        }
        return hit;
    }

    /* ================================================================
       工具
       ================================================================ */

    private String nvl(String s)
    {
        return s == null ? "" : s;
    }
}
