package com.ruoyi.framework.config;

import org.apache.catalina.connector.Connector;
import org.springframework.boot.web.embedded.tomcat.TomcatConnectorCustomizer;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tomcat 服务器配置
 *
 * 解决批量上传文件数量较多时报错的问题：
 * org.apache.tomcat.util.http.fileupload.impl.FileCountLimitExceededException: attachment
 *
 * 原因：Tomcat 9.0.42+ 的 Connector 新增 maxPartCount 限制（默认 50），
 * 限制单个 multipart/form-data 请求中 part（文件+表单字段）的数量。
 * Spring Boot 2.5 未提供该属性的配置项（server.tomcat.max-part-count 不存在），
 * 因此通过自定义 Connector 定制器放开限制。
 *
 * @author ruoyi
 */
@Configuration
public class TomcatConfig
{
    /**
     * 放开 multipart 请求的 part 数量限制（默认 50 个）
     *
     * 说明：
     * - 设为 -1 表示不限制；但文件数上限仍受 maxParameterCount（默认 10000）约束，
     *   该值作为兜底防止请求 part 数无限增长。
     * - 若使用外置 Tomcat 部署，需在 server.xml 的 Connector 上配置
     *   maxPartCount="-1"（或所需的上限值）。
     */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> tomcatPartCountCustomizer()
    {
        return factory -> factory.addConnectorCustomizers(new TomcatConnectorCustomizer()
        {
            @Override
            public void customize(Connector connector)
            {
                connector.setMaxPartCount(-1);
            }
        });
    }
}
