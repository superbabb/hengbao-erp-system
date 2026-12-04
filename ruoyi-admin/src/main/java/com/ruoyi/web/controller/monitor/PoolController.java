package com.ruoyi.web.controller.monitor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

/**
 * 连接池监控
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/monitor/pool")
public class PoolController
{
    @Autowired
    private Map<String, HikariDataSource> dataSources;

    @PreAuthorize("@ss.hasPermi('monitor:pool:list')")
    @GetMapping()
    public AjaxResult getInfo()
    {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, HikariDataSource> entry : dataSources.entrySet())
        {
            HikariDataSource ds = entry.getValue();
            HikariPoolMXBean mx = ds.getHikariPoolMXBean();
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("beanName", entry.getKey());
            one.put("poolName", ds.getPoolName());
            one.put("active", mx == null ? 0 : mx.getActiveConnections());
            one.put("idle", mx == null ? 0 : mx.getIdleConnections());
            one.put("total", mx == null ? 0 : mx.getTotalConnections());
            one.put("waiting", mx == null ? 0 : mx.getThreadsAwaitingConnection());
            one.put("minIdle", ds.getMinimumIdle());
            one.put("maxPoolSize", ds.getMaximumPoolSize());
            one.put("jdbcUrl", ds.getJdbcUrl());
            one.put("leakDetectionThreshold", ds.getLeakDetectionThreshold());
            list.add(one);
        }
        return AjaxResult.success(list);
    }
}
