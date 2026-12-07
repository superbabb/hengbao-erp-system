package com.hengbao.system;

import com.hengbao.file.mapper.WorkflowLookupMapper;
import com.hengbao.file.service.DevProcessService;
import com.hengbao.file.service.DevTaskDispatchService;
import com.hengbao.file.service.GroupDispatchService;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 在派发或提交事务成功后生成待办通知。
 * @author pigzhu
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class DispatchNoticeListener {
    private final UserNoticeMapper notices;
    private final WorkflowLookupMapper users;

    /**
     * 通知业务组收到的新需求。
     * @param assigned 组级派发事件
     */
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void assigned(GroupDispatchService.Assigned assigned) {
        for (String group : assigned.groups()) {
            String role = group + "_leader";
            for (var target : users.usersByRole(role)) {
                push(target.userId(), "assign_new", assigned.fileId(), "新需求派到本组",
                        assigned.fileName(), "/mytask?tab=pendingAssign");
            }
        }
    }

    /**
     * 通知开发人员收到的工序。
     * @param assigned 工序派发事件
     */
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void task(DevTaskDispatchService.Assigned assigned) {
        for (long userId : assigned.developerIds()) {
            push(userId, "task_new", assigned.taskNo(), "新任务",
                    Objects.toString(assigned.taskName(), assigned.taskNo()), "/mytask?tab=0");
        }
    }

    /**
     * 通知派发员验收已提交的工序。
     * @param submitted 工序提交信息
     */
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void submitted(DevProcessService.Submitted submitted) {
        for (var target : users.usersByRole(submitted.group() + "_leader")) {
            push(target.userId(), "process_done", submitted.taskNo(), "待验收",
                    submitted.developerName() + "提交了「" + Objects.toString(submitted.taskName(), submitted.taskNo()) + "」",
                    "/mytask?tab=verify");
        }
    }

    /**
     * 写入已完成业务的站内通知。
     * @param userId 收件人
     * @param type 通知类型
     * @param id 业务编号
     * @param title 通知标题
     * @param text 通知内容
     * @param link 页面入口
     */
    private void push(long userId, String type, String id, String title, String text, String link) {
        try {
            notices.push(userId, type, id, title, Objects.toString(text, title), link);
        } catch (RuntimeException exception) {
            log.warn("业务通知写入失败，类型={}，编号={}", type, id, exception);
        }
    }
}

