package com.ruoyi.framework.config;

import java.util.HashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import com.ruoyi.common.enums.DataSourceType;
import com.ruoyi.framework.datasource.DynamicDataSource;
import com.zaxxer.hikari.HikariDataSource;

/**
 * HikariCP 数据源配置
 *
 * @author ruoyi
 */
@Configuration
public class DataSourceConfig
{
    /**
     * 主库数据源，参数取自 spring.datasource.pool
     */
    @Bean
    @ConfigurationProperties("spring.datasource.pool")
    public HikariDataSource masterDataSource()
    {
        return new HikariDataSource();
    }

    @Bean(name = "dynamicDataSource")
    @Primary
    public DataSource dataSource(HikariDataSource masterDataSource)
    {
        Map<Object, Object> targetDataSources = new HashMap<>();
        targetDataSources.put(DataSourceType.MASTER.name(), masterDataSource);
        return new DynamicDataSource(masterDataSource, targetDataSources);
    }
}
