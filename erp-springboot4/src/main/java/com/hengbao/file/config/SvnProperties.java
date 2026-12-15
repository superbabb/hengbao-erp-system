package com.hengbao.file.config;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 绑定 SVN 资源访问配置，包含仓库地址、认证、路径白名单、超时和缓存有效期。
 * @author pigzhu
 */
@Data
@ToString(exclude = "password")
@Component
@ConfigurationProperties(prefix = "svn")
public class SvnProperties
{
    private boolean enabled;

    private String baseUrl;

    /** 出站改写目标；配置后请求发往该地址，校验与落库仍用 baseUrl */
    private String upstreamUrl;

    private String username;

    private String password;

    private List<String> allowedPrefixes = new ArrayList<>();

    private int connectTimeoutMs = 5000;

    private int readTimeoutMs = 30000;

    private int dirCacheSeconds = 300;

    private int archiveCacheSeconds = 1800;
}
