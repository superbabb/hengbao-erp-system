package com.hengbao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * ERP 后端启动入口，启用 Spring Boot 自动配置和应用组件扫描。
 * @author pigzhu
 */
@SpringBootApplication
public class ErpApplication {
    /**
     * 启动 ERP 后端 Spring Boot 应用。
     * @param args 应用启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ErpApplication.class, args);
    }
}
