package com.ruoyi.file.config;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SVN 资源代理配置。
 * <p>
 * 配置键：{@code svn.*}。密码走环境变量 SVN_PASS，不落仓库。
 */
@Data
@Component
@ConfigurationProperties(prefix = "svn")
public class SvnProperties
{
    /** 总开关 */
    private boolean enabled = true;

    /** 仓库根地址，如 http://192.168.20.3/svn/ */
    private String baseUrl;

    /** 出站改写目标；配置后请求发往该地址，校验与落库仍用 baseUrl */
    private String upstreamUrl;

    private String username;

    private String password;

    /** 允许访问的路径前缀，逗号分隔；不在其中一律拒绝 */
    private List<String> allowedPrefixes = new ArrayList<>();

    private int connectTimeoutMs = 5000;

    private int readTimeoutMs = 30000;

    /** 目录列表缓存秒数 */
    private int dirCacheSeconds = 300;

    /** 压缩包清单缓存秒数 */
    private int archiveCacheSeconds = 1800;
}
