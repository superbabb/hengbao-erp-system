package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.service.HomeSummaryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 提供当前用户的首页概览接口。
 * @author pigzhu
 */
@RestController
public class HomeSummaryController {
    private final HomeSummaryService summary;

    /**
     * 初始化首页概览接口依赖。
     * @param summary 首页概览服务
     */
    public HomeSummaryController(HomeSummaryService summary) {
        this.summary = summary;
    }

    /**
     * 获取当前用户的首页概览。
     * @param user 当前认证用户
     * @return 包含角色、工作身份和业务计数的响应
     */
    @GetMapping("/system/file/home/summary")
    public AjaxResult summary(@AuthenticationPrincipal CurrentUser user) {
        return AjaxResult.success(summary.summary(user));
    }
}
