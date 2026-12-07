package com.hengbao.file.service;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.DevTaskReportMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 使用项目的 Word 模板生成软件开发任务指示书和需求列表。
 * @author pigzhu
 */
@Service
public class SoftwareTaskDocuments {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}|\\[(seqNo|desc)]");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final DevTaskReadService tasks;
    private final DevTaskReadMapper reads;
    private final DevTaskReportMapper reports;
    private final Path templates;

    /**
     * 初始化任务和模板目录。
     * @param tasks 开发任务权限查询
     * @param reads 需求条目查询
     * @param reports 项目任务顺序查询
     * @param directory Word 模板目录
     */
    public SoftwareTaskDocuments(DevTaskReadService tasks, DevTaskReadMapper reads, DevTaskReportMapper reports,
                                 @Value("${erp.files.task-template-dir:}") String directory) {
        this.tasks = tasks;
        this.reads = reads;
        this.reports = reports;
        var local = Path.of("template");
        this.templates = directory.isBlank() ? Files.isDirectory(local) ? local : Path.of("..", "template")
                : Path.of(directory);
    }

    /**
     * 生成所选的任务文档。
     * @param taskId 任务 ID
     * @param kind 文档类别
     * @param user 当前认证用户
     * @return 文档名称和内容
     * @throws IOException 读取模板或写入文档失败
     */
    public Document render(long taskId, String kind, CurrentUser user) throws IOException {
        var task = tasks.requireTask(taskId, user);
        if (!"system".equals(task.getLineType())) {
            throw new ServiceException("该任务无软件开发任务书");
        }
        boolean instruction = switch (kind) {
            case "instruction" -> true;
            case "requirements" -> false;
            default -> throw new ServiceException("任务书类型无效");
        };
        String title = instruction ? "软件开发任务指示书" : "软件开发任务需求列表";
        Path template = templates.resolve(instruction ? "1_软件开发任务指示书_V1.6.docx" : "2_软件开发任务需求列表_V1.5.docx");
        if (!Files.isRegularFile(template)) {
            throw new ServiceException("任务书模板不存在");
        }
        var data = Map.of("taskNo", Objects.toString(task.getTaskNo(), ""), "programName",
                Objects.toString(task.getProjectName(), ""), "releaseTime", format(task.getCreateTime()),
                "expectFinishTime", format(task.getExpectFinishTime()));
        boolean upgrade = task.getProjectId() != null && reports.upgrade(taskId, task.getProjectId());
        try (var stream = Files.newInputStream(template); var document = new XWPFDocument(stream);
             var output = new ByteArrayOutputStream()) {
            if (!instruction) {
                List<String> requirements = reads.taskRequirements(taskId);
                if (requirements.isEmpty() && task.getProjectId() != null) {
                    requirements = reads.projectRequirements(task.getProjectId());
                }
                for (var table : document.getTables()) {
                    requirements(table, requirements);
                }
            }
            document.getParagraphs().forEach(paragraph -> replace(paragraph, data, upgrade));
            document.getTables().forEach(table -> table.getRows().forEach(row -> row.getTableCells().forEach(
                    cell -> cell.getParagraphs().forEach(paragraph -> replace(paragraph, data, upgrade)))));
            document.write(output);
            return new Document(task.getTaskNo() + "-" + title + ".docx", output.toByteArray());
        }
    }

    /**
     * 用需求条目复制模板行，保留至少十行。
     * @param table 模板表格
     * @param items 开发需求
     */
    private void requirements(XWPFTable table, List<String> items) {
        for (int index = 0; index + 1 < table.getNumberOfRows(); index++) {
            var marker = table.getRow(index);
            if (marker.getTableCells().stream().noneMatch(cell -> cell.getText().contains("{{items}}"))) {
                continue;
            }
            var model = (CTRow) table.getRow(index + 1).getCtRow().copy();
            table.removeRow(index + 1);
            table.removeRow(index);
            var content = items.stream().filter(item -> item != null && !item.isBlank()).toList();
            for (int i = 0; i < Math.max(10, content.size()); i++) {
                var row = new XWPFTableRow((CTRow) model.copy(), table);
                var values = Map.of("seqNo", i < content.size() ? Integer.toString(i + 1) : "",
                                    "desc", i < content.size() ? content.get(i) : "");
                row.getTableCells().forEach(cell -> cell.getParagraphs().forEach(paragraph -> replace(paragraph, values, false)));
                table.addRow(row, index + i);
            }
            return;
        }
    }

    /**
     * 填写段落变量及任务类型的勾选框。
     * @param paragraph 模板段落
     * @param values 模板变量
     * @param upgrade 是否为升级任务
     */
    private void replace(XWPFParagraph paragraph, Map<String, String> values, boolean upgrade) {
        String text = paragraph.getText();
        if (text.contains("新单") && text.contains("升级")) {
            var symbols = paragraph.getRuns().stream().flatMap(run -> run.getCTR().getSymList().stream())
                    .filter(symbol -> "Wingdings".equals(symbol.getFont())).toList();
            if (symbols.size() == 2) {
                for (int i = 0; i < 2; i++) {
                    symbols.get(i).setChar(i == (upgrade ? 1 : 0) ? new byte[]{0, (byte) 0xFE}
                            : new byte[]{(byte) 0xF0, (byte) 0xA8});
                }
            }
        }
        var matcher = PLACEHOLDER.matcher(text);
        if (!matcher.find()) {
            return;
        }
        String replaced = matcher.replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                values.getOrDefault(match.group(1) == null ? match.group(2) : match.group(1), "")));
        List<XWPFRun> runs = paragraph.getRuns();
        if (!runs.isEmpty()) {
            for (var run : runs) {
                var xml = run.getCTR();
                while (xml.sizeOfTArray() > 0) {
                    xml.removeT(0);
                }
            }
            runs.getFirst().setText(replaced);
        }
    }

    /**
     * 格式化任务书日期。
     * @param date 日期
     * @return 上海时区的日期时间
     */
    private String format(Date date) {
        return date == null ? "" : TIME.format(date.toInstant());
    }

    /**
     * 可直接发送的 Word 文件。
     * @author pigzhu
     */
    public record Document(String name, byte[] content) {}
}

