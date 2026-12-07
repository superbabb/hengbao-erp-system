package com.hengbao.system;

import com.hengbao.file.service.RequirementLifecycle.Submitted;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

/**
 * 在需求提交后向审核人员发出站内通知。
 * @author pigzhu
 */
@Slf4j
@Component
public class RequirementNoticeListener {
    private final UserNoticeMapper notices;

    /**
     * 初始化通知写入依赖。
     * @param notices 站内通知 Mapper
     */
    public RequirementNoticeListener(UserNoticeMapper notices) {
        this.notices = notices;
    }

    /**
     * 为已提交的需求生成未读审核提醒。
     * @param submitted 已提交需求的信息
     */
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void submitted(Submitted submitted) {
        String who = StringUtils.hasText(submitted.submitterName()) ? submitted.submitterName() : "提交人";
        try {
            notices.notifySubmitted(submitted.fileId(), who + " 提交了「" + submitted.fileName() + "」");
        } catch (RuntimeException exception) {
            log.warn("需求提交提醒写入失败，文件 ID={}", submitted.fileId(), exception);
        }
    }
}
