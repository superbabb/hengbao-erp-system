package com.hengbao.file.service;

import com.hengbao.file.domain.FileLogRow;
import com.hengbao.file.mapper.FileLogReadMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

/**
 * 以 Excel 工作簿导出筛选后的文件业务日志。
 * @author pigzhu
 */
@Service
public class FileLogExport {
    private static final String[] HEADINGS = {"操作类型", "项目名称", "业务类型", "文件名称", "版本", "大小",
            "操作人员", "操作 IP", "操作时间", "备注"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final FileLogReadMapper mapper;

    /**
     * 初始化文件日志导出依赖。
     * @param mapper 文件日志查询 Mapper
     */
    public FileLogExport(FileLogReadMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 写出与日志筛选条件一致的工作簿。
     * @param filter 文件日志筛选条件
     * @param response Excel 下载响应
     * @throws IOException 工作簿写出失败
     */
    public void write(FileLogRow filter, HttpServletResponse response) throws IOException {
        var records = mapper.list(filter);
        try (var workbook = new SXSSFWorkbook(100)) {
            workbook.setCompressTempFiles(true);
            int page = 1;
            Sheet sheet = sheet(workbook, page);
            int offset = 1;
            for (FileLogRow item : records) {
                if (offset >= SpreadsheetVersion.EXCEL2007.getMaxRows()) {
                    sheet = sheet(workbook, ++page);
                    offset = 1;
                }
                String date = item.getOperTime() == null ? "" : TIME.format(item.getOperTime().toInstant());
                row(sheet.createRow(offset++), item.getOperType(), item.getProjectName(),
                        Objects.toString(item.getBusinessTypeName(), item.getBusinessType()), item.getFileName(),
                        item.getVersionNumber(), Objects.toString(item.getFileSize(), ""),
                        Objects.toString(item.getOperUserNickName(), item.getOperUserName()), item.getOperIp(),
                        date, item.getRemark());
            }
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment().filename("文件业务日志.xlsx", StandardCharsets.UTF_8).build().toString());
            workbook.write(response.getOutputStream());
        }
    }

    /**
     * 创建含表头的日志工作表。
     * @param workbook 导出工作簿
     * @param page 当前工作表序号
     * @return 已设置表头的工作表
     */
    private Sheet sheet(SXSSFWorkbook workbook, int page) {
        Sheet sheet = workbook.createSheet("文件业务日志" + page);
        row(sheet.createRow(0), HEADINGS);
        sheet.createFreezePane(0, 1);
        return sheet;
    }

    /**
     * 写入一行日志字段。
     * @param row 行对象
     * @param values 表头或业务字段
     */
    private void row(Row row, String... values) {
        for (int index = 0; index < values.length; index++) {
            row.createCell(index).setCellValue(Objects.toString(values[index], ""));
        }
    }
}
