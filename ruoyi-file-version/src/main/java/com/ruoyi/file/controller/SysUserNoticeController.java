package com.ruoyi.file.controller;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.file.service.ISysUserNoticeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 站内通知：首页右下角角标与弹窗的数据来源。
 * <p>
 * 不设权限注解，收件人恒为当前登录人，数据范围在 Service 层按 user_id 收敛。
 */
@RestController
@RequestMapping("/system/notice")
public class SysUserNoticeController
{
    @Autowired
    private ISysUserNoticeService sysUserNoticeService;

    /**
     * 拉取本人未读通知
     */
    @GetMapping("/unread")
    public AjaxResult unread()
    {
        Long userId = SecurityUtils.getUserId();
        return AjaxResult.success(sysUserNoticeService.pullUnread(userId));
    }

    /**
     * 按ID标记已读
     */
    @PutMapping("/read")
    public AjaxResult read(@RequestBody Map<String, Object> body)
    {
        Long userId = SecurityUtils.getUserId();
        List<Long> ids = new ArrayList<>();
        Object raw = body == null ? null : body.get("ids");
        if (raw instanceof List)
        {
            for (Object o : (List<?>) raw)
            {
                if (o == null)
                {
                    continue;
                }
                try
                {
                    ids.add(Long.valueOf(String.valueOf(o)));
                }
                catch (NumberFormatException ignored)
                {
                    // 非法ID直接跳过
                }
            }
        }
        sysUserNoticeService.markRead(userId, ids);
        return AjaxResult.success();
    }

    /**
     * 全部标记已读
     */
    @PutMapping("/readAll")
    public AjaxResult readAll()
    {
        sysUserNoticeService.markAllRead(SecurityUtils.getUserId());
        return AjaxResult.success();
    }
}
