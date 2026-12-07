package com.hengbao.file.service;

import cn.hutool.core.util.IdUtil;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.DevProcessRow;
import com.hengbao.file.domain.DevTaskRow;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.DevProcessWriteMapper;
import com.hengbao.file.mapper.DevTaskReadMapper;
import com.hengbao.file.mapper.DevTaskWriteMapper;
import com.hengbao.file.mapper.GroupDispatchMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 按支线工序建单或补派，维护任务与需求、项目、工业化单的关联。
 * @author pigzhu
 */
@Service
@RequiredArgsConstructor
public class DevTaskDispatchService {
    private final DevTaskWriteMapper writes;
    private final DevProcessWriteMapper processWrites;
    private final DevTaskReadMapper reads;
    private final DevTaskReadService queries;
    private final GroupDispatchMapper groups;
    private final DevProcessService processes;
    private final FileEntryChanges changes;
    private final ApplicationEventPublisher events;

    /**
     * 派发选中的工序，按支线复用未结单任务。
     * @param input 派发单
     * @param user 当前认证用户
     * @return 新建或补派的任务
     */
    @Transactional
    public DevTaskRow dispatch(Input input, CurrentUser user) {
        String line = input.lineType();
        String group = DevProcessService.groupOf(line);
        DevProcessService.requireManager(user, group);
        boolean system = "system".equals(line);
        if ("data".equals(group) || (system && (!StringUtils.hasText(input.projectType()) || !StringUtils.hasText(input.category())))) {
            throw new ServiceException("请选择有效的支线和任务分类");
        }
        if (writes.dispatchLock() < 0) {
            throw new ServiceException("派发繁忙，请重试");
        }

        var comboId = clean(input.comboId());
        var paramId = clean(input.paramId());
        if (system && (comboId != null || paramId != null)) {
            throw new ServiceException("组合和参数单仅用于工业化");
        }
        var order = paramId == null ? null : writes.order(paramId);
        if (paramId != null && (order == null || !Objects.equals(comboId, clean(order.comboId())))) {
            throw new ServiceException("工业化单与组合不匹配");
        }
        var fileIds = targets(input, comboId);
        String main = fileIds.isEmpty() ? null : fileIds.getFirst();
        var actor = user.account().getUserName();
        String projectName = system ? clean(input.projectName()) : null;
        String projectId = projectName == null ? null : project(projectName, actor);
        var attributes = projectId == null ? null : writes.projectAttributes(projectId);
        if (attributes != null) {
            projectValue(attributes.projectType(), input.projectType());
            projectValue(attributes.category(), input.category());
        }

        var task = findTask(input, main, comboId);
        var ids = new LinkedHashSet<>(fileIds);
        if (task != null && main != null) {
            ids.addAll(processWrites.fileIds(task.getTaskId()));
        }
        var files = ids.stream().sorted().map(changes::lockRequirement).toList();
        String source = comboId != null || main == null ? null : writes.sourceAssignment(main, group);
        if (StringUtils.hasText(input.assignId()) && comboId == null && !input.assignId().equals(source)) {
            throw new ServiceException("派发记录已变更，请刷新");
        }
        for (var file : files) {
            if (!RequirementLifecycle.released(file.getAuditStatus())
                    || (!system && comboId == null && groups.combos(file.getFileId()) != 0)) {
                throw new ServiceException("所选需求不可派发");
            }
            if (projectId != null && file.getProjectId() != null && !file.getProjectId().equals(projectId)) {
                throw new ServiceException("需求已属于其他项目");
            }
            Long occupied = writes.openTask(file.getFileId(), line);
            if (occupied != null && (task == null || !occupied.equals(task.getTaskId()))) {
                throw new ServiceException("需求已有开发中的同线任务");
            }
        }

        boolean fresh = task == null;
        if (fresh) {
            task = new DevTaskRow();
            task.setTaskId(IdUtil.getSnowflakeNextId());
            task.setTaskNo(queries.nextNumber(input.category(), line));
            task.setLineType(line);
            task.setGroupCode(group);
            task.setProjectId(projectId);
            task.setProjectName(projectName != null ? projectName : files.stream()
                    .filter(file -> Objects.equals(main, file.getFileId())).map(FileRow::getFileName).findFirst().orElse(null));
            task.setCategory(input.category());
            task.setProjectType(input.projectType());
            task.setOrderNo(clean(input.orderNo()));
            task.setSourceFileId(main);
            task.setSourceAssignId(source);
            task.setComboId(comboId);
            task.setRemark(input.remark());
            task.setCreateBy(actor);
        }
        long taskId = task.getTaskId();
        String dataType = order == null ? (fresh ? null : reads.taskDataType(taskId)) : order.dataType();
        var steps = DevTaskReadService.steps(line, "正式数据".equals(dataType));
        var previous = fresh ? List.<DevProcessRow>of() : reads.taskProcesses(taskId);
        var scope = ids.isEmpty() ? List.of("NOFILE:" + taskId) : List.copyOf(ids);
        if (!fresh && main != null && !processWrites.fileIds(taskId).containsAll(scope)
                && previous.stream().anyMatch(p -> !"0".equals(p.getStatus()) && !"9".equals(p.getStatus()))) {
            throw new ServiceException("已有工序提交，请通过任务编辑追加需求");
        }
        var picked = new LinkedHashSet<String>();
        var recipients = new LinkedHashSet<Long>();
        var planned = new ArrayList<DevProcessRow>();
        var restore = new ArrayList<DevProcessRow>();
        for (var item : input.items()) {
            int index = steps.stream().map(DevTaskReadService.Step::code).toList().indexOf(item.processCode());
            if (index < 0 || !picked.add(item.processCode())) {
                throw new ServiceException("请选择有效且不重复的工序");
            }
            if (!(fresh && main == null)) {
                for (var before : steps.subList(0, index)) {
                    if (previous.stream().noneMatch(p -> before.code().equals(p.getProcessCode()) && DevTaskReadService.complete(p))) {
                        throw new ServiceException("前序工序还未完成");
                    }
                }
            }
            var developer = processes.developer(group, item.devUserId());
            recipients.add(developer.userId());
            var date = parseDate(item.expectFinishTime());
            if (date != null && (task.getExpectFinishTime() == null || date.after(task.getExpectFinishTime()))) {
                task.setExpectFinishTime(date);
            }
            if (fresh && input.items().size() == 1) {
                task.setDevelopUserId(developer.userId());
                task.setDevelopUserName(developer.userName());
                task.setDevelopUserNickName(developer.nickName());
            }
            var step = steps.get(index);
            if (previous.stream().filter(p -> item.processCode().equals(p.getProcessCode())).anyMatch(p -> !notApplicable(p))) {
                throw new ServiceException("工序已派发，请刷新");
            }
            for (String id : scope) {
                var old = previous.stream().filter(p -> id.equals(p.getFileId()) && item.processCode().equals(p.getProcessCode()))
                        .findFirst().orElse(null);
                var row = new DevProcessRow();
                row.setProcessId(old == null ? IdUtil.getSnowflakeNextIdStr() : old.getProcessId());
                row.setFileId(id);
                row.setTaskId(taskId);
                row.setLineType(line);
                row.setProcessCode(step.code());
                row.setProcessName(step.name());
                row.setNeedAttach(step.attachment() ? "1" : "0");
                row.setSeqNo(index + 1);
                row.setDevUserId(developer.userId());
                row.setDevUserName(developer.userName());
                row.setCreateBy(actor);
                (old == null ? planned : restore).add(row);
            }
        }
        if (fresh) {
            writes.insertTask(task);
        } else {
            task.setUpdateBy(actor);
            writes.appendTask(task);
        }
        writeFiles(files, task, projectId, projectName, source, user);
        planned.forEach(writes::insertProcess);
        restore.forEach(row -> writes.restoreProcess(row.getProcessId(), row.getDevUserId(), row.getDevUserName()));
        if (system && input.requirements() != null) {
            saveRequirements(taskId, input.requirements(), actor);
        }
        if (order != null) {
            writes.bindOrder(IdUtil.getSnowflakeNextIdStr(), taskId, order, actor);
        }
        events.publishEvent(new Assigned(task.getTaskNo(), task.getProjectName(), List.copyOf(recipients)));
        return task;
    }

    /**
     * 解析派发需求。组合派发使用组合当前的成员。
     * @param input 派发单
     * @param comboId 组合 ID
     * @return 需求 ID
     */
    private List<String> targets(Input input, String comboId) {
        if (comboId != null) {
            groups.lockCombo(comboId);
            var members = writes.comboFiles(comboId);
            if (members.isEmpty()) {
                throw new ServiceException("组合不可派发");
            }
            return members;
        }
        var ids = new LinkedHashSet<String>();
        if (input.fileIds() != null) {
            input.fileIds().stream().filter(StringUtils::hasText).forEach(ids::add);
        }
        if (StringUtils.hasText(input.fileId())) {
            ids.addFirst(input.fileId().trim());
        }
        return List.copyOf(ids);
    }

    /**
     * 查找并锁定可补派的任务。
     * @param input 派发单
     * @param fileId 主需求 ID
     * @param comboId 组合 ID
     * @return 可补派的任务
     */
    private DevTaskRow findTask(Input input, String fileId, String comboId) {
        Long requested = input.taskId();
        if (requested == null && comboId != null) {
            var task = reads.latestTask(input.lineType(), fileId, comboId, null);
            requested = task != null && !"40".equals(task.getTaskStatus()) ? task.getTaskId() : null;
        } else if (requested == null && fileId != null) {
            requested = writes.openTask(fileId, input.lineType());
        }
        if (requested == null) {
            return null;
        }
        var task = processWrites.lockTask(requested);
        if (task == null || !"20".equals(task.getTaskStatus()) || !input.lineType().equals(task.getLineType())
                || !Objects.equals(comboId, task.getComboId())
                || (input.taskId() != null && (!Objects.equals(fileId, task.getSourceFileId()) || comboId != null))) {
            throw new ServiceException("任务不可补派");
        }
        return task;
    }

    /**
     * 校验并沿用已存在项目的类型或分类。
     * @param stored 现有项目属性
     * @param requested 提交的任务属性
     * @return 应使用的属性
     */
    static String projectValue(String stored, String requested) {
        if (!StringUtils.hasText(stored)) {
            return requested;
        }
        if (StringUtils.hasText(requested) && !stored.equals(requested)) {
            throw new ServiceException("项目类型或分类与现有项目不一致");
        }
        return stored;
    }

    /**
     * 获取或创建系统线项目。
     * @param name 项目名称
     * @param actor 创建账号
     * @return 项目 ID
     */
    private String project(String name, String actor) {
        String id = writes.project(name);
        if (id == null) {
            id = IdUtil.getSnowflakeNextIdStr();
            writes.insertProject(id, name, actor);
        }
        return id;
    }

    /**
     * 关联任务需求并同步项目和开发状态。
     * @param files 锁定的需求
     * @param task 开发任务
     * @param projectId 项目 ID
     * @param projectName 项目名称
     * @param source 组派发 ID
     * @param user 当前认证用户
     */
    private void writeFiles(List<FileRow> files, DevTaskRow task, String projectId, String projectName,
                            String source, CurrentUser user) {
        for (var file : files) {
            writes.link(task.getTaskId(), file.getFileId(), user.account().getUserName());
            if (projectId != null) {
                file.setProjectId(projectId);
                file.setProjectName(projectName);
            }
            if ("60".equals(file.getAuditStatus()) || ("40".equals(file.getAuditStatus()) && source != null)) {
                file.setAuditStatus("50");
            }
            changes.update(file, user);
        }
    }

    /**
     * 替换任务级开发需求条目。
     * @param taskId 任务 ID
     * @param requirements 有序的需求条目
     * @param actor 更新账号
     */
    void saveRequirements(long taskId, List<String> requirements, String actor) {
        writes.clearRequirements(taskId);
        int seqNo = 0;
        for (String item : requirements) {
            if (StringUtils.hasText(item)) {
                writes.requirement(IdUtil.getSnowflakeNextIdStr(), taskId, ++seqNo, item.trim(), actor);
            }
        }
    }

    /**
     * 判断旧工序是否曾被标记为不适用。
     * @param process 旧工序
     * @return 不适用时为 true
     */
    private boolean notApplicable(DevProcessRow process) {
        return "9".equals(process.getStatus()) && Objects.toString(process.getDevRemark(), "").startsWith("【不适用】");
    }

    /**
     * 读取页面提交的上海时区日期时间。
     * @param value 日期时间文本
     * @return 对应时间，空值表示未填写
     */
    static Date parseDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return Date.from(LocalDateTime.parse(value.trim().replace(' ', 'T')).atZone(ZoneId.of("Asia/Shanghai")).toInstant());
        } catch (DateTimeParseException _) {
            throw new ServiceException("日期时间格式有误");
        }
    }

    /**
     * 将空白可选值归一为空值。
     * @param value 表单文本
     * @return 去首尾空格的文本
     */
    private String clean(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 派发单信息。
     * @author pigzhu
     */
    public record Input(String fileId, String assignId, Long taskId, @NotBlank String lineType,
                        String projectType, String category, String orderNo, String projectName, List<String> fileIds,
                        List<String> requirements, String remark, String comboId, String paramId,
                        @NotEmpty List<@NotNull @Valid Item> items) {}

    /**
     * 单道工序的派发对象和预计完成时间。
     * @author pigzhu
     */
    public record Item(@NotBlank String processCode, @NotNull Long devUserId, String expectFinishTime) {}

    /**
     * 新工序的接收人通知。
     * @author pigzhu
     */
    public record Assigned(String taskNo, String taskName, List<Long> developerIds) {}
}

