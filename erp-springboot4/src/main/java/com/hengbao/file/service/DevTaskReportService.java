package com.hengbao.file.service;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.mapper.DevProcessWriteMapper;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.DevTaskReportMapper;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.service.FileDownloadService.Item;
import com.hengbao.file.service.FileDownloadService.Transfer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 汇总工序报告并定位当前或归档轮次的附件。
 * @author pigzhu
 */
@Service
@RequiredArgsConstructor
public class DevTaskReportService {
    private final DevTaskReportMapper reports;
    private final DevTaskReadMapper reads;
    private final DevTaskReadService tasks;
    private final DevProcessWriteMapper processes;
    private final FileEntryMapper files;
    private final RequirementAttachments attachments;
    private final FileDownloadService downloads;

    /**
     * 汇总需求或指定任务的工序和附件数量。
     * @param fileId 需求 ID
     * @param taskId 可选的任务 ID
     * @return 报告内容
     */
    public Map<String, Object> report(String fileId, Long taskId) {
        var file = files.selectById(fileId);
        var task = taskId == null ? null : reportTask(taskId);
        if (task != null && !fileId.equals(task.getSourceFileId()) && !processes.fileIds(taskId).contains(fileId)
                && !("NOFILE:" + taskId).equals(fileId)) {
            throw new ServiceException("任务与需求不匹配");
        }
        if ((file == null || "1".equals(file.getDeleteFlag())) && !(task != null && ("NOFILE:" + taskId).equals(fileId))) {
            throw new ServiceException("需求不存在");
        }
        var rows = task == null ? reads.fileProcesses(fileId) : task.getProcesses();
        List<Map<String, Object>> lines = new ArrayList<>();
        if (task != null) {
            lines.add(taskLine(task, rows));
        } else {
            var byTask = rows.stream().filter(row -> row.getTaskId() != null)
                    .collect(Collectors.groupingBy(DevProcessRow::getTaskId, LinkedHashMap::new, Collectors.toList()));
            for (var entry : byTask.entrySet()) {
                var related = reads.task(entry.getKey());
                if (related != null && !"1".equals(related.getDelFlag())) {
                    lines.add(taskLine(related, entry.getValue()));
                }
            }
            var byAssignment = rows.stream().filter(row -> row.getTaskId() == null && row.getAssignId() != null)
                    .collect(Collectors.groupingBy(DevProcessRow::getAssignId));
            for (var line : reports.lines(fileId)) {
                var value = line(line.assignId(), line.lineType(), line.groupCode(), line.assignLevel(),
                        line.devUserName(), line.devUserNickName(), byAssignment.getOrDefault(line.assignId(), List.of()));
                value.put("assignTime", line.assignTime());
                value.put("upperVerifyTime", line.upperVerifyTime());
                value.put("upperVerifyName", line.upperVerifyName());
                lines.add(value);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fileId", fileId);
        result.put("taskId", taskId == null ? null : taskId.toString());
        result.put("fileName", file == null ? task.getTaskNo() : file.getFileName());
        result.put("reqCode", file == null ? null : file.getReqCode());
        result.put("projectName", file == null ? task.getProjectName() : file.getProjectName());
        result.put("auditStatus", file == null ? null : file.getAuditStatus());
        result.put("currentPath", file == null ? null : file.getCurrentPath());
        result.put("processCount", rows.size());
        result.put("attachCount", rows.stream().filter(row -> StringUtils.hasText(row.getAttachPath())).count());
        result.put("lines", lines);
        return result;
    }

    /**
     * 下载当前或历史工序的单个附件。
     * @param processId 工序 ID
     * @return 附件下载项
     */
    public Transfer processAttachment(String processId) {
        var row = processes.process(processId);
        if (row == null) {
            row = reports.archived(processId);
        }
        if (row == null || !StringUtils.hasText(row.getAttachPath())) {
            throw new ServiceException("工序附件不存在");
        }
        if (row.getTaskId() != null) {
            reportTask(row.getTaskId());
        }
        var item = attachment(row.getAttachPath(), row.getAttachName());
        return new Transfer(item.name(), false, List.of(item));
    }

    /**
     * 下载任务自己保存的附件。
     * @param taskId 任务 ID
     * @param user 当前认证用户
     * @return 任务附件
     */
    public Transfer taskAttachment(long taskId, CurrentUser user) {
        var task = tasks.requireTask(taskId, user);
        var item = attachment(task.getAttachPath(), task.getAttachName());
        return new Transfer(item.name(), false, List.of(item));
    }

    /**
     * 打包需求下工序附件。
     * @param fileId 需求 ID
     * @return ZIP 下载项
     */
    public Transfer requirementZip(String fileId) {
        var file = files.selectById(fileId);
        if (file == null || "1".equals(file.getDeleteFlag())) {
            throw new ServiceException("需求不存在");
        }
        return zip(file.getFileName(), reads.fileProcesses(fileId), List.of(), false);
    }

    /**
     * 打包任务工序附件，并可包含关联需求表。
     * @param id 任务 ID
     * @param includeFiles 是否包含需求表
     * @return ZIP 下载项
     */
    public Transfer taskZip(long id, boolean includeFiles) {
        var task = reportTask(id);
        return zip("任务附件-" + task.getTaskNo(), task.getProcesses(), includeFiles ? processes.fileIds(id) : List.of(),
                includeFiles);
    }

    /**
     * 查询存续中的报告任务和工序。
     * @param id 任务 ID
     * @return 当前任务
     */
    private DevTaskRow reportTask(long id) {
        var task = reads.task(id);
        if (task == null || "1".equals(task.getDelFlag())) {
            throw new ServiceException("任务不存在");
        }
        task.setProcesses(reads.taskProcesses(id));
        return task;
    }

    /**
     * 将开发任务转换为报告的单条支线。
     * @param task 开发任务
     * @param rows 支线工序
     * @return 报告支线
     */
    private Map<String, Object> taskLine(DevTaskRow task, List<DevProcessRow> rows) {
        var line = line(task.getSourceAssignId(), task.getLineType(), task.getGroupCode(), "staff",
                task.getDevelopUserName(), task.getDevelopUserNickName(), rows);
        line.put("taskId", task.getTaskId().toString());
        line.put("assignTime", task.getCreateTime());
        line.put("done", "40".equals(task.getTaskStatus()));
        return line;
    }

    /**
     * 组织支线、工序和附件标记。
     * @param assignId 派发 ID
     * @param lineType 支线编码
     * @param group 组编码
     * @param level 派发层级
     * @param userName 开发人员账号
     * @param nickName 开发人员昵称
     * @param rows 工序
     * @return 报告支线
     */
    private Map<String, Object> line(String assignId, String lineType, String group, String level, String userName,
                                     String nickName, List<DevProcessRow> rows) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("assignId", assignId);
        line.put("lineType", lineType);
        line.put("groupCode", group);
        line.put("assignLevel", level);
        line.put("devUserName", userName);
        line.put("devUserNickName", nickName);
        line.put("done", rows.stream().allMatch(DevTaskReadService::complete));
        line.put("processes", rows.stream().sorted(Comparator.comparing(DevProcessRow::getSeqNo,
                Comparator.nullsLast(Integer::compareTo))).map(this::reportProcess).toList());
        return line;
    }

    /**
     * 生成报告工序字段且隐藏物理存储路径。
     * @param row 工序记录
     * @return 报告工序
     */
    private Map<String, Object> reportProcess(DevProcessRow row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("processId", row.getProcessId());
        item.put("seqNo", row.getSeqNo());
        item.put("processName", row.getProcessName());
        item.put("processCode", row.getProcessCode());
        item.put("status", row.getStatus());
        item.put("needAttach", row.getNeedAttach());
        item.put("attachName", row.getAttachName());
        item.put("hasAttach", StringUtils.hasText(row.getAttachPath()));
        item.put("devRemark", row.getDevRemark());
        item.put("verifyRemark", row.getVerifyRemark());
        item.put("devUserName", row.getDevUserName());
        item.put("devUserNickName", row.getDevUserNickName());
        item.put("devFinishTime", row.getDevFinishTime());
        item.put("packageName", row.getPackageName());
        return item;
    }

    /**
     * 定位单个工序或任务附件。
     * @param stored 存储位置
     * @param name 原始文件名
     * @return 附件下载项
     */
    private Item attachment(String stored, String name) {
        var path = attachments.readable(stored);
        return new Item(downloads.safeName(StringUtils.hasText(name) ? name : path.getFileName().toString()),
                path, null, null);
    }

    /**
     * 生成 ZIP 内的文件清单并消除重名。
     * @param name ZIP 文件名
     * @param rows 工序记录
     * @param fileIds 要包含的需求表
     * @param split 是否为需求表和附件分别建目录
     * @return ZIP 下载项
     */
    private Transfer zip(String name, List<DevProcessRow> rows, List<String> fileIds, boolean split) {
        var result = new ArrayList<Item>();
        Set<String> used = new HashSet<>();
        for (String fileId : fileIds) {
            try {
                var file = downloads.file(fileId);
                if (!file.zip()) {
                    add(result, used, "需求表/", file.items().getFirst());
                }
            } catch (ServiceException _) {
                // 缺失的历史附件从压缩包中跳过。
            }
        }
        Set<String> processPaths = new HashSet<>();
        for (var row : rows) {
            if (!StringUtils.hasText(row.getAttachPath()) || !processPaths.add(row.getAttachPath())) {
                continue;
            }
            try {
                var item = attachment(row.getAttachPath(), row.getAttachName());
                String label = Objects.toString(row.getProcessName(), "") + "-" + Objects.toString(row.getDevUserName(), "");
                add(result, used, split ? "工序附件/" : "",
                        new Item(downloads.safeName(label + "-" + item.name()), item.path(), null, null));
            } catch (ServiceException _) {
                // 缺失的历史附件从压缩包中跳过。
            }
        }
        if (result.isEmpty()) {
            throw new ServiceException("没有可下载的附件");
        }
        return new Transfer(downloads.safeName(name) + ".zip", true, result);
    }

    /**
     * 添加附件并为同名条目分配后缀。
     * @param items ZIP 中的附件
     * @param used 已使用的条目名
     * @param prefix ZIP 目录
     * @param item 待添加附件
     */
    private void add(List<Item> items, Set<String> used, String prefix, Item item) {
        String base = item.name();
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        String ext = dot > 0 ? base.substring(dot) : "";
        String entry = prefix + base;
        for (int suffix = 2; !used.add(entry); suffix++) {
            entry = prefix + stem + "(" + suffix + ")" + ext;
        }
        items.add(new Item(entry, item.path(), item.file(), item.version()));
    }
}

