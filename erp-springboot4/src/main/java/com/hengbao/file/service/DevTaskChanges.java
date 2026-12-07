package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.mapper.DevProcessWriteMapper;
import com.hengbao.file.mapper.DevTaskChangeMapper;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.DevTaskWriteMapper;
import com.hengbao.file.mapper.GroupDispatchMapper;
import com.hengbao.file.mapper.PublishComboMapper;
import com.hengbao.file.mapper.WorkflowLookupMapper.UserOption;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

/**
 * 管理开发任务编辑、删除重派、返工和终止。
 * @author pigzhu
 */
@Service
@RequiredArgsConstructor
public class DevTaskChanges {
    private final DevTaskChangeMapper writes;
    private final DevTaskWriteMapper dispatch;
    private final DevProcessWriteMapper processWrites;
    private final DevTaskReadMapper reads;
    private final DevTaskDispatchService dispatchService;
    private final DevProcessService processService;
    private final GroupDispatchMapper groupMapper;
    private final GroupDispatchService groupService;
    private final PublishComboMapper combos;
    private final FileEntryChanges files;
    private final FileOperationLog logs;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;

    /**
     * 保存基本信息与需求变更，归档被移除的工序。
     * @param input 任务编辑请求
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void edit(Edit input, CurrentUser user, String ip) {
        if (dispatch.dispatchLock() < 0) {
            throw new ServiceException("任务正在修改，请重试");
        }
        var task = lockedTask(input.taskId(), user);
        if ("40".equals(task.getTaskStatus())) {
            throw new ServiceException("已结单任务不可编辑");
        }
        long id = task.getTaskId();
        var current = fileIds(task);
        var add = requestedIds(input.addFileIds());
        var remove = requestedIds(input.removeFileIds());
        add.removeAll(current);
        if (!current.containsAll(remove)) {
            throw new ServiceException("需求关联已变更，请刷新");
        }
        var after = new LinkedHashSet<>(current);
        after.removeAll(remove);
        after.addAll(add);
        boolean changedFiles = !add.isEmpty() || !remove.isEmpty();
        boolean system = "system".equals(task.getLineType());
        if (changedFiles && (!system || after.isEmpty())) {
            throw new ServiceException("任务不可变更关联需求");
        }
        if (StringUtils.hasText(input.projectName()) && !system
                && !input.projectName().trim().equals(task.getProjectName())) {
            throw new ServiceException("该支线不能修改项目");
        }
        String before = snapshot(task, current);
        var all = new LinkedHashSet<>(current);
        all.addAll(after);
        var locked = all.stream().sorted().map(files::lockRequirement).toList();
        if (changedFiles && locked.stream().anyMatch(f -> "60".equals(f.getAuditStatus()))) {
            throw new ServiceException("已完成的需求不能变更关联");
        }
        var originalRows = reads.taskProcesses(id);
        if (!add.isEmpty() && originalRows.isEmpty()) {
            throw new ServiceException("任务尚无可复制的工序");
        }
        String actor = user.account().getUserName();
        if (system && StringUtils.hasText(input.projectName())
                && !input.projectName().trim().equals(task.getProjectName())) {
            String name = input.projectName().trim();
            String projectId = dispatch.project(name);
            if (projectId == null) {
                projectId = IdUtil.getSnowflakeNextIdStr();
                dispatch.insertProject(projectId, name, actor);
            }
            for (var file : locked) {
                String existing = file.getProjectId();
                if (current.contains(file.getFileId()) && StringUtils.hasText(existing)
                        && task.getProjectId() != null && !existing.equals(task.getProjectId()) && !existing.equals(projectId)) {
                    throw new ServiceException("需求已属于其他项目");
                }
            }
            task.setProjectId(projectId);
            task.setProjectName(name);
        }
        for (var file : locked) {
            String fid = file.getFileId();
            if (remove.contains(fid)) {
                archive(task, null, fid, actor, "移除任务关联需求");
                writes.unlink(id, fid);
            } else if (add.contains(fid)) {
                if (!RequirementLifecycle.released(file.getAuditStatus()) || dispatch.openTask(fid, task.getLineType()) != null
                        || (file.getProjectId() != null && !Objects.equals(task.getProjectId(), file.getProjectId()))) {
                    throw new ServiceException("所选需求不可添加");
                }
                dispatch.link(id, fid, actor);
                var source = originalRows.getFirst();
                var copied = copy(source, id, fid, source.getAssignId(), "0", null, actor);
                copied.setDevUserId(source.getDevUserId());
                copied.setDevUserName(source.getDevUserName());
                writes.insertProcess(copied);
            }
            if (after.contains(fid) && task.getProjectId() != null) {
                file.setProjectId(task.getProjectId());
                file.setProjectName(task.getProjectName());
                files.update(file, user);
            }
        }
        if (changedFiles) {
            task.setSourceFileId(after.getFirst());
        }
        var attributes = !system || task.getProjectId() == null ? null : dispatch.projectAttributes(task.getProjectId());
        String type = DevTaskDispatchService.projectValue(attributes == null ? null : attributes.projectType(), input.projectType());
        String category = DevTaskDispatchService.projectValue(attributes == null ? null : attributes.category(), input.category());
        if (StringUtils.hasText(type)) {
            task.setProjectType(type);
        }
        if (StringUtils.hasText(category) && !category.equals(task.getCategory())) {
            if (task.getTaskNo() == null || !task.getTaskNo().matches("(DS|QS|IN)\\d{6}-\\d+")) {
                throw new ServiceException("原任务编号不可重算");
            }
            String prefix = system ? "BOXLABEL".equals(category) ? "QS" : "DS" : "IN";
            String head = prefix + task.getTaskNo().substring(2, 9);
            task.setTaskNo(head + String.format(java.util.Locale.ROOT, "%02d", reads.maxTaskSequence(head) + 1));
            task.setCategory(category);
        }
        if (input.orderNo() != null) {
            task.setOrderNo(input.orderNo());
        }
        if (input.remark() != null) {
            task.setRemark(input.remark());
        }
        if (input.workerRemark() != null) {
            task.setWorkerRemark(input.workerRemark());
        }
        if (StringUtils.hasText(input.expectFinishTime())) {
            var date = DevTaskDispatchService.parseDate(input.expectFinishTime());
            task.setExpectFinishTime(date);
            task.setDispatchExpectTime(date);
        }
        task.setUpdateBy(actor);
        writes.edit(task);
        if (system && input.requirements() != null) {
            dispatchService.saveRequirements(id, input.requirements(), actor);
        }
        String snapshot = snapshot(task, List.copyOf(after));
        if (!before.equals(snapshot)) {
            writes.record(task, "edit", before, snapshot, actor);
        }
        if (changedFiles) {
            processService.closeIfDone(task, input.remark(), user, ip);
        }
    }

    /**
     * 归档旧工业化任务，使该支线可以重新派发。
     * @param fileId 需求 ID
     * @param line 任务支线
     * @param user 当前认证用户
     */
    @Transactional
    public void deleteAndRedispatch(String fileId, String line, CurrentUser user) {
        if (!"industrial_dev".equals(line)) {
            throw new ServiceException("该支线不能删除重派");
        }
        if (dispatch.dispatchLock() < 0) {
            throw new ServiceException("派发繁忙，请重试");
        }
        DevProcessService.requireManager(user, "industrial");
        Long id = dispatch.openTask(fileId, line);
        if (id == null) {
            throw new ServiceException("没有可重派的任务");
        }
        var task = lockedTask(id, user);
        if ("40".equals(task.getTaskStatus())) {
            throw new ServiceException("已结单任务不可重派");
        }
        String actor = user.account().getUserName();
        archive(task, null, null, actor, "删除重派");
        writes.retire(id, actor);
    }

    /**
     * 更换旧人员级支线未提交的工序负责人。
     * @param id 人员级派发 ID
     * @param newUserId 新开发人员 ID
     * @param remark 改派说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void reassign(String id, Long newUserId, String remark, CurrentUser user, String ip) {
        var assignment = staff(id, user);
        var file = files.lockRequirement(assignment.fileId());
        if (!"staff".equals(assignment.assignLevel()) || assignment.devUserId() == null
                || Objects.equals(assignment.devUserId(), newUserId) || assignment.upperVerifyTime() != null
                || !"50".equals(file.getAuditStatus())) {
            throw new ServiceException("该派发不可改派");
        }
        var developer = processService.developer(assignment.groupCode(), newUserId);
        if (writes.reassign(id, developer.userId(), developer.userName()) == 0) {
            throw new ServiceException("没有可改派的工序");
        }
        writes.assignee(id, developer.userId(), developer.userName(), developer.nickName());
        logs.record(file, user, ip, new FileOperationLog.Action("reassign", null, null, remark, null, null));
    }

    /**
     * 从指定工序开始返工旧人员级支线。
     * @param id 人员级派发 ID
     * @param processId 可选的返工点
     * @param newUserId 返工人员 ID
     * @param remark 返工说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void reworkLine(String id, String processId, Long newUserId, String remark, CurrentUser user, String ip) {
        var assignment = staff(id, user);
        var file = files.lockRequirement(assignment.fileId());
        var rows = writes.assignmentProcesses(id);
        if (!List.of("50", "60").contains(file.getAuditStatus()) || rows.isEmpty()
                || rows.stream().anyMatch(row -> !"2".equals(row.getStatus()))) {
            throw new ServiceException("该支线暂不可返工");
        }
        var from = StringUtils.hasText(processId) ? rows.stream().filter(row -> processId.equals(row.getProcessId()))
                .findFirst().orElseThrow(() -> new ServiceException("返工点无效")) : rows.getFirst();
        var developer = processService.developer(assignment.groupCode(), newUserId == null ? assignment.devUserId() : newUserId);
        var actor = user.account();
        String reworkId = IdUtil.getSnowflakeNextIdStr();
        groupMapper.insert(new GroupDispatchMapper.Assignment(reworkId, assignment.fileId(), assignment.groupCode(),
                assignment.versionId(), "rework", assignment.parentAssignId(), assignment.lineType(),
                actor.getUserName(), actor.getNickName(), remark));
        writes.assignee(reworkId, developer.userId(), developer.userName(), developer.nickName());
        for (var row : rows) {
            boolean keep = row.getSeqNo() < from.getSeqNo();
            var next = copy(row, null, row.getFileId(), reworkId, keep ? "2" : "0", keep ? null : developer, actor.getUserName());
            if (keep) {
                next.setDevUserId(row.getDevUserId());
                next.setDevUserName(row.getDevUserName());
                next.setAttachPath(row.getAttachPath());
                next.setAttachName(row.getAttachName());
                next.setDevRemark(row.getDevRemark());
                next.setDevFinishTime(row.getDevFinishTime());
            }
            writes.insertProcess(next);
        }
        reopenFile(file.getFileId(), remark, user, ip);
    }

    /**
     * 归档返工点及其后续工序，重派返工点。
     * @param id 任务 ID
     * @param code 工序编码
     * @param newUserId 返工人员 ID
     * @param remark 返工说明
     * @param single 是否从工业化单道工序发起
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void reworkTask(long id, String code, Long newUserId, String remark, boolean single, CurrentUser user, String ip) {
        var task = lockedTask(id, user);
        boolean closed = "40".equals(task.getTaskStatus());
        if ("data".equals(task.getGroupCode()) || (single ? !"industrial".equals(task.getGroupCode())
                || (!closed && !"20".equals(task.getTaskStatus())) : !closed)) {
            throw new ServiceException("该任务暂不可返工");
        }
        var rows = reads.taskProcesses(id);
        var candidates = rows.stream().filter(row -> row.getSeqNo() != null)
                .filter(row -> !StringUtils.hasText(code) || code.equals(row.getProcessCode())).toList();
        var from = candidates.stream().min(Comparator.comparing(DevProcessRow::getSeqNo))
                .orElseThrow(() -> new ServiceException("返工点无效"));
        if (single && (!StringUtils.hasText(code) || candidates.stream().anyMatch(row -> !DevTaskReadService.complete(row)))) {
            throw new ServiceException("只能从已完成的工序返工");
        }
        var developer = processService.developer(task.getGroupCode(), newUserId == null ? from.getDevUserId() : newUserId);
        String actor = user.account().getUserName();
        var ids = fileIds(task);
        String before = snapshot(task, ids);
        archive(task, from.getSeqNo(), null, actor, Objects.toString(remark, "工序返工"));
        for (String fileId : ids.isEmpty() ? List.of("NOFILE:" + id) : ids) {
            writes.insertProcess(copy(from, id, fileId, from.getAssignId(), "0", developer, actor));
        }
        if (closed) {
            writes.reopen(id, actor);
            task.setTaskStatus("20");
            if (StringUtils.hasText(task.getComboId())) {
                writes.reopenCombo(task.getComboId());
            }
        }
        for (String fileId : ids.stream().sorted().toList()) {
            reopenFile(fileId, remark, user, ip);
        }
        writes.record(task, "rework", before, snapshot(task, ids), actor);
        events.publishEvent(new DevTaskDispatchService.Assigned(task.getTaskNo(), task.getProjectName(), List.of(developer.userId())));
    }

    /**
     * 终止尚未开工的派发，或结束已办理工序的任务支线。
     * @param id 派发、组合或任务标识
     * @param line 支线编码
     * @param remark 终止说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    @Transactional
    public void terminate(String id, String line, String remark, CurrentUser user, String ip) {
        if (dispatch.dispatchLock() < 0) {
            throw new ServiceException("派发繁忙，请重试");
        }
        if (id.startsWith("TASK:")) {
            long taskId;
            try {
                taskId = Long.parseLong(id.substring("TASK:".length()));
            } catch (NumberFormatException _) {
                throw new ServiceException("任务标识无效");
            }
            var task = lockedTask(taskId, user);
            if ((StringUtils.hasText(line) && !line.equals(task.getLineType())) || !fileIds(task).isEmpty()) {
                throw new ServiceException("任务与终止范围不匹配");
            }
            endTask(task, remark, user, ip);
            return;
        }
        if (id.startsWith("COMBO:")) {
            String comboId = id.substring("COMBO:".length());
            DevProcessService.requireManager(user, "industrial");
            if (!"1".equals(groupMapper.lockCombo(comboId))) {
                throw new ServiceException("组合当前不可终止");
            }
            String selected = StringUtils.hasText(line) ? line : null;
            var taskIds = writes.comboTasks(comboId, selected);
            if (selected != null && taskIds.isEmpty()) {
                throw new ServiceException("没有可终止的支线");
            }
            var actor = user.account();
            if (selected == null && writes.closeCombo(comboId, actor.getUserName(), actor.getNickName(), remark) == 0) {
                throw new ServiceException("组合已变更，请刷新");
            }
            for (long taskId : taskIds) {
                endTask(lockedTask(taskId, user), remark, user, ip);
            }
            if (selected == null) {
                combos.items(List.of(comboId)).stream().map(item -> item.getFileId()).distinct().sorted()
                        .forEach(fileId -> processService.finishFile(fileId, remark, user, ip));
            }
            return;
        }
        var assignment = writes.assignment(id);
        if (assignment == null || !"group".equals(assignment.assignLevel()) || "1".equals(assignment.closeFlag())) {
            throw new ServiceException("该派发不可终止");
        }
        DevProcessService.requireManager(user, assignment.groupCode());
        var taskIds = writes.assignmentTasks(id, assignment.fileId(), assignment.groupCode(),
                StringUtils.hasText(line) ? line : null);
        if (taskIds.size() > 1) {
            throw new ServiceException("请从具体工序任务终止");
        }
        if (taskIds.isEmpty()) {
            groupService.close(id, remark, user, ip);
        } else {
            endTask(lockedTask(taskIds.getFirst(), user), remark, user, ip);
        }
    }

    /**
     * 用不适用标记补齐未派工序并结束任务。
     * @param task 锁定的任务
     * @param remark 终止说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    private void endTask(DevTaskRow task, String remark, CurrentUser user, String ip) {
        long id = task.getTaskId();
        var rows = reads.taskProcesses(id);
        if (!"20".equals(task.getTaskStatus()) || rows.isEmpty() || rows.stream().anyMatch(row -> !DevTaskReadService.complete(row))) {
            throw new ServiceException("请先办理已派发工序");
        }
        var ids = fileIds(task);
        String before = snapshot(task, ids);
        var defs = DevTaskReadService.steps(task.getLineType(), "正式数据".equals(reads.taskDataType(id)));
        String actor = user.account().getUserName();
        var scope = ids.isEmpty() ? rows.stream().map(DevProcessRow::getFileId).distinct().toList() : ids;
        for (String fileId : scope) {
            for (int index = 0; index < defs.size(); index++) {
                var step = defs.get(index);
                if (rows.stream().anyMatch(row -> fileId.equals(row.getFileId()) && step.code().equals(row.getProcessCode()))) {
                    continue;
                }
                var row = new DevProcessRow();
                row.setProcessId(IdUtil.getSnowflakeNextIdStr());
                row.setTaskId(id);
                row.setFileId(fileId);
                row.setLineType(task.getLineType());
                row.setProcessCode(step.code());
                row.setProcessName(step.name());
                row.setNeedAttach(step.attachment() ? "1" : "0");
                row.setSeqNo(index + 1);
                row.setStatus("9");
                row.setDevRemark("【不适用】" + Objects.toString(remark, "派发人员终止本线"));
                row.setCreateBy(actor);
                writes.insertProcess(row);
            }
        }
        processService.closeIfDone(task, remark, user, ip);
        task.setTaskStatus("40");
        writes.record(task, "terminate", before, snapshot(task, ids), actor);
    }

    /**
     * 锁定任务并验证组级操作权限。
     * @param id 任务 ID
     * @param user 当前认证用户
     * @return 锁定的任务
     */
    private DevTaskRow lockedTask(long id, CurrentUser user) {
        var task = processWrites.lockTask(id);
        if (task == null) {
            throw new ServiceException("任务不存在");
        }
        DevProcessService.requireManager(user, task.getGroupCode());
        return task;
    }

    /**
     * 获取可管理的人员级派发记录。
     * @param id 派发 ID
     * @param user 当前认证用户
     * @return 锁定的派发记录
     */
    private DevTaskChangeMapper.Assignment staff(String id, CurrentUser user) {
        var item = writes.assignment(id);
        if (item == null || !List.of("staff", "rework").contains(item.assignLevel()) || "1".equals(item.closeFlag())
                || "data".equals(item.groupCode())) {
            throw new ServiceException("该派发不可操作");
        }
        DevProcessService.requireManager(user, item.groupCode());
        return item;
    }

    /**
     * 查询任务需求 ID，兼容只有主需求的旧任务。
     * @param task 开发任务
     * @return 关联需求 ID
     */
    private List<String> fileIds(DevTaskRow task) {
        var ids = new ArrayList<>(processWrites.fileIds(task.getTaskId()));
        if (StringUtils.hasText(task.getSourceFileId())) {
            ids.remove(task.getSourceFileId());
            ids.addFirst(task.getSourceFileId());
        }
        return ids;
    }

    /**
     * 去除重复的需求 ID。
     * @param requested 表单中的需求 ID
     * @return 有序需求 ID 集合
     */
    private LinkedHashSet<String> requestedIds(List<String> requested) {
        return requested == null ? new LinkedHashSet<>() : requested.stream().filter(StringUtils::hasText)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 复制工序定义并分配新工序 ID。
     * @param old 原工序
     * @param taskId 任务 ID
     * @param fileId 需求 ID
     * @param assignId 派发 ID
     * @param status 新状态
     * @param developer 可选的开发人员
     * @param actor 创建账号
     * @return 新工序
     */
    private DevProcessRow copy(DevProcessRow old, Long taskId, String fileId, String assignId, String status,
                               UserOption developer, String actor) {
        var row = new DevProcessRow();
        row.setProcessId(IdUtil.getSnowflakeNextIdStr());
        row.setTaskId(taskId);
        row.setFileId(fileId);
        row.setAssignId(assignId);
        row.setLineType(old.getLineType());
        row.setProcessCode(old.getProcessCode());
        row.setProcessName(old.getProcessName());
        row.setNeedAttach(old.getNeedAttach());
        row.setSeqNo(old.getSeqNo());
        row.setStatus(status);
        if (developer != null) {
            row.setDevUserId(developer.userId());
            row.setDevUserName(developer.userName());
        }
        row.setCreateBy(actor);
        return row;
    }

    /**
     * 将工序历史和当前轮增删保持在同一事务内。
     * @param task 开发任务
     * @param seq 可选的返工起点
     * @param fileId 可选的需求 ID
     * @param actor 操作账号
     * @param reason 归档原因
     */
    private void archive(DevTaskRow task, Integer seq, String fileId, String actor, String reason) {
        int saved = writes.archive(task.getTaskId(), seq, fileId, task.getTaskNo(), actor, reason);
        if (saved != writes.removeProcesses(task.getTaskId(), seq, fileId)) {
            throw new ServiceException("工序已变更，请刷新");
        }
    }

    /**
     * 返工时将已完成需求恢复为开发中并写日志。
     * @param fileId 需求 ID
     * @param remark 返工说明
     * @param user 当前认证用户
     * @param ip 请求来源
     */
    private void reopenFile(String fileId, String remark, CurrentUser user, String ip) {
        var file = files.lockRequirement(fileId);
        String previous = file.getAuditStatus();
        if ("60".equals(previous)) {
            file.setAuditStatus("50");
            files.update(file, user);
        }
        logs.record(file, user, ip, new FileOperationLog.Action("rework", null, null, remark, previous, file.getAuditStatus()));
    }

    /**
     * 生成任务变更日志快照。
     * @param task 开发任务
     * @param ids 关联需求 ID
     * @return JSON 快照
     */
    private String snapshot(DevTaskRow task, List<String> ids) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("taskNo", task.getTaskNo());
        state.put("taskStatus", task.getTaskStatus());
        state.put("projectId", task.getProjectId());
        state.put("projectName", task.getProjectName());
        state.put("projectType", task.getProjectType());
        state.put("category", task.getCategory());
        state.put("orderNo", task.getOrderNo());
        state.put("expectFinishTime", task.getExpectFinishTime());
        state.put("remark", task.getRemark());
        state.put("workerRemark", task.getWorkerRemark());
        state.put("fileIds", ids);
        return json.writeValueAsString(state);
    }

    /**
     * 任务基本信息和关联需求编辑表单。
     * @author pigzhu
     */
    public record Edit(@NotNull Long taskId, String projectName, String projectType, String category, String orderNo,
                       String remark, String workerRemark, String expectFinishTime, List<String> addFileIds,
                       List<String> removeFileIds, List<String> requirements) {}
}

