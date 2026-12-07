package com.hengbao.file.service;

import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.mapper.DevProcessWriteMapper;
import com.hengbao.file.mapper.DevProcessWriteMapper.Submission;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.FileEntryMapper;
import com.hengbao.file.mapper.WorkflowLookupMapper;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 办理工序提交、验收及改派，按工序完成情况推进任务和需求。
 * @author pigzhu
 */
@Service
@RequiredArgsConstructor
public class DevProcessService {
    private final DevProcessWriteMapper writes;
    private final DevTaskReadMapper reads;
    private final FileEntryMapper entries;
    private final FileEntryChanges changes;
    private final FileOperationLog logs;
    private final WorkflowLookupMapper users;
    private final RequirementAttachments attachments;
    private final ApplicationEventPublisher events;

    /**
     * 提交工序结果，数据组可直接完成。
     * @param processId 工序 ID
     * @param file 工序附件
     * @param remark 开发说明
     * @param packageName 工业化包名
     * @param user 当前认证用户
     * @param ip 请求来源
     * @return 操作提示
     */
    @Transactional
    public String complete(String processId, MultipartFile file, String remark, String packageName,
                           CurrentUser user, String ip) {
        var process = lockProcess(processId);
        String group = groupOf(process.getLineType());
        var actor = user.account();
        boolean assigned = process.getDevUserId() != null;
        if (assigned ? !Objects.equals(actor.getUserId(), process.getDevUserId())
                : !actor.isAdmin() && user.roles().stream().noneMatch(role -> PatternMatchUtils.simpleMatch(role, group))) {
            throw new ServiceException("无权办理该工序");
        }
        if (!"0".equals(process.getStatus())) {
            throw new ServiceException("该工序已提交");
        }
        boolean upload = file != null && !file.isEmpty();
        if ("1".equals(process.getNeedAttach()) && !upload && !StringUtils.hasText(process.getAttachPath())) {
            throw new ServiceException("请上传工序附件");
        }
        String pack = null;
        if ("ind_package".equals(process.getProcessCode())) {
            if (!StringUtils.hasText(packageName)) {
                throw new ServiceException("请填写包名");
            }
            pack = packageName.trim();
        }
        var stored = upload ? attachments.store(file) : null;
        boolean data = "data".equals(group);
        var result = new Submission(data ? "2" : "1", actor.getUserId(), actor.getUserName(),
                stored == null ? null : stored.path().toString(), upload ? file.getOriginalFilename() : null, remark, pack);
        if (writes.submit(process, result) == 0) {
            throw new ServiceException("工序已变更，请刷新");
        }
        if (process.getTaskId() != null && pack != null) {
            writes.updatePackage(process.getTaskId(), pack);
        }
        if (data) {
            finishFile(process.getFileId(), remark, user, ip);
            return "已完成";
        }
        if (process.getTaskId() != null) {
            var task = reads.task(process.getTaskId());
            events.publishEvent(new Submitted(group, task.getTaskNo(), task.getProjectName(),
                    Objects.toString(actor.getNickName(), actor.getUserName())));
        }
        return "已提交";
    }

    /**
     * 通过或退回同批已提交工序。
     * @param processId 工序 ID
     * @param pass 是否通过
     * @param remark 验收意见
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void verify(String processId, boolean pass, String remark, CurrentUser user, String ip) {
        var process = lockProcess(processId);
        String group = groupOf(process.getLineType());
        if ("data".equals(group) || !GroupDispatchService.manages(user, group)) {
            throw new ServiceException("无权验收该工序");
        }
        var actor = user.account();
        if (!"1".equals(process.getStatus()) || writes.verify(process, pass ? "2" : "0", actor.getUserName(),
                Objects.toString(actor.getNickName(), actor.getUserName()), remark) == 0) {
            throw new ServiceException("该工序不在待验收状态");
        }
        if (pass) {
            if (process.getTaskId() != null) {
                closeIfDone(reads.task(process.getTaskId()), remark, user, ip);
            }
            finishFile(process.getFileId(), remark, user, ip);
        }
    }

    /**
     * 将同批未提交工序改派到同组人员。
     * @param processId 工序 ID
     * @param newUserId 新开发人员 ID
     * @param user 当前认证用户
     */
    @Transactional
    public void reassign(String processId, Long newUserId, CurrentUser user) {
        var process = lockProcess(processId);
        String group = groupOf(process.getLineType());
        requireManager(user, group);
        var developer = developer(group, newUserId);
        if (!"0".equals(process.getStatus()) || writes.reassign(process, developer.userId(), developer.userName()) == 0) {
            throw new ServiceException("只有待办理工序可换人");
        }
    }

    /**
     * 查找有资格办理指定组工序的开发人员。
     * @param group 业务组
     * @param userId 开发人员 ID
     * @return 启用的组成员
     */
    WorkflowLookupMapper.UserOption developer(String group, Long userId) {
        return users.usersByRole(group).stream().filter(option -> Objects.equals(option.userId(), userId))
                .findFirst().orElseThrow(() -> new ServiceException("请选择有效的组内人员"));
    }

    /**
     * 确认当前账号可管理指定组。
     * @param user 当前认证用户
     * @param group 业务组
     */
    static void requireManager(CurrentUser user, String group) {
        if (!GroupDispatchService.manages(user, group)) {
            throw new ServiceException("无权操作该组工序");
        }
    }

    /**
     * 获取支线所属业务组。
     * @param line 支线编码
     * @return 业务组编码
     */
    static String groupOf(String line) {
        if (line == null) {
            throw new ServiceException("工序支线无效");
        }
        return switch (line) {
            case "system", "data" -> line;
            case "industrial_dev" -> "industrial";
            default -> throw new ServiceException("工序支线无效");
        };
    }

    /**
     * 锁定所属任务后读取工序的当前状态。
     * @param processId 工序 ID
     * @return 当前工序
     */
    DevProcessRow lockProcess(String processId) {
        var process = writes.process(processId);
        if (process == null) {
            throw new ServiceException("工序不存在");
        }
        if (process.getTaskId() != null) {
            var task = writes.lockTask(process.getTaskId());
            if (task == null || "40".equals(task.getTaskStatus())) {
                throw new ServiceException("任务已关闭");
            }
            process = writes.process(processId);
            if (process == null) {
                throw new ServiceException("工序已变更，请刷新");
            }
        }
        return process;
    }

    /**
     * 每张关联需求的工序均完成后结单。
     * @param task 开发任务
     * @param remark 验收意见
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    void closeIfDone(DevTaskRow task, String remark, CurrentUser user, String ip) {
        long id = task.getTaskId();
        var rows = reads.taskProcesses(id);
        var fileIds = writes.fileIds(id);
        var stepCodes = DevTaskReadService.steps(task.getLineType(), "正式数据".equals(reads.taskDataType(id)))
                .stream().map(DevTaskReadService.Step::code).toList();
        var complete = rows.stream().filter(DevTaskReadService::complete).collect(Collectors.groupingBy(
                DevProcessRow::getFileId, Collectors.mapping(DevProcessRow::getProcessCode, Collectors.toSet())));
        List<String> scope = fileIds.isEmpty() ? rows.stream().map(DevProcessRow::getFileId).distinct().toList() : fileIds;
        if (rows.isEmpty() || rows.stream().anyMatch(row -> !DevTaskReadService.complete(row))
                || scope.stream().anyMatch(fileId -> !complete.containsKey(fileId) || !complete.get(fileId).containsAll(stepCodes))
                || writes.closeTask(id, user.account().getUserName()) == 0) {
            return;
        }
        if (StringUtils.hasText(task.getComboId())) {
            writes.finishCombo(task.getComboId());
        }
        for (String fileId : scope.stream().sorted().toList()) {
            finishFile(fileId, remark, user, ip);
        }
    }

    /**
     * 所有组和组合办结后更新需求状态。
     * @param fileId 需求 ID
     * @param remark 办理说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    void finishFile(String fileId, String remark, CurrentUser user, String ip) {
        if (!StringUtils.hasText(fileId) || fileId.startsWith("NOFILE:")) {
            return;
        }
        var file = entries.lock(fileId);
        if (file == null || !("50".equals(file.getAuditStatus()) || "40".equals(file.getAuditStatus()))
                || !writes.canFinish(fileId)) {
            return;
        }
        String previous = file.getAuditStatus();
        file.setAuditStatus("60");
        changes.update(file, user);
        logs.record(file, user, ip, new FileOperationLog.Action("finish", null, null, remark, previous, "60"));
    }

    /**
     * 已提交工序的验收提醒。
     * @author pigzhu
     */
    public record Submitted(String group, String taskNo, String taskName, String developerName) {}
}

