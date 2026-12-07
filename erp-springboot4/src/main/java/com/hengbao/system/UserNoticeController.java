package com.hengbao.system;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供当前用户的未读通知查询和已读操作。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/notice")
public class UserNoticeController {
    private static final int BATCH_SIZE = 1000;
    private final UserNoticeMapper notices;

    /**
     * 初始化通知查询依赖。
     * @param notices 站内通知 Mapper
     */
    public UserNoticeController(UserNoticeMapper notices) {
        this.notices = notices;
    }

    /**
     * 获取当前用户的未读通知。
     * @param user 当前认证用户
     * @return 未读总数及最近 50 条未读通知
     */
    @GetMapping("/unread")
    public AjaxResult unread(@AuthenticationPrincipal CurrentUser user) {
        var items = notices.unread(user.account().getUserId());
        long total = items.isEmpty() ? 0 : items.getFirst().unreadTotal();
        return AjaxResult.success(Map.of("total", total, "items", items));
    }

    /**
     * 按 ID 将当前用户的通知标记为已读。
     * @param user 当前认证用户
     * @param input 待标记的通知 ID
     * @return 已读操作响应
     */
    @PutMapping("/read")
    @Transactional
    public AjaxResult read(@AuthenticationPrincipal CurrentUser user, @RequestBody ReadRequest input) {
        if (input.ids() != null) {
            var ids = input.ids().stream().filter(Objects::nonNull).map(UserNoticeController::parseId)
                    .filter(Objects::nonNull).distinct().toList();
            for (int start = 0; start < ids.size(); start += BATCH_SIZE) {
                notices.read(user.account().getUserId(), ids.subList(start, Math.min(start + BATCH_SIZE, ids.size())));
            }
        }
        return AjaxResult.success();
    }

    /**
     * 将当前用户的全部未读通知标为已读。
     * @param user 当前认证用户
     * @return 已读操作响应
     */
    @PutMapping("/readAll")
    public AjaxResult readAll(@AuthenticationPrincipal CurrentUser user) {
        notices.readAll(user.account().getUserId());
        return AjaxResult.success();
    }

    /**
     * 转换前端传入的通知 ID。
     * @param raw 数字或字符串表示的通知 ID
     * @return 有效通知 ID，格式无效时为 null
     */
    private static Long parseId(Object raw) {
        try {
            return Long.valueOf(raw.toString());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * 批量标记已读的请求参数。
     * @author pigzhu
     */
    public record ReadRequest(List<Object> ids) {}
}
