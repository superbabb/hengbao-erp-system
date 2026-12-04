package com.ruoyi.framework.config;

import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.ruoyi.common.utils.DateUtils;
import java.util.TimeZone;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * 程序注解配置
 *
 * @author ruoyi
 */
@Configuration
// 表示通过aop框架暴露该代理对象,AopContext能够访问
@EnableAspectJAutoProxy(exposeProxy = true)
// 指定要扫描的Mapper类的包的路径
@MapperScan("com.ruoyi.**.mapper")
public class ApplicationConfig
{
    /**
     * 时区配置 + Long 序列化为字符串。
     * <p>
     * 2026-09-22：本项目用雪花 ID（19 位，如 {@code 2102357032865632256}），
     * 而 JS 的 Number 只有 53 位尾数，存不住 19 位整数。
     * <p>
     * 静默出错的路径：后端下发 JSON 数字 → JS 存成最近的 double →
     * 再序列化回 JSON 时写出「最短等价十进制串」（{@code ...632256} 被写成
     * {@code ...632300}）→ 后端拿这个错值去查，就报「任务不存在」。
     * <p>
     * 转成字符串下发即可根治；前端原样回传，后端 Long 照常接收。
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jacksonObjectMapperCustomization()
    {
        return jacksonObjectMapperBuilder -> jacksonObjectMapperBuilder
                .simpleDateFormat(DateUtils.YYYY_MM_DD_HH_MM_SS)
                .timeZone(TimeZone.getDefault())
                .serializerByType(Long.class, ToStringSerializer.instance)
                .serializerByType(Long.TYPE, ToStringSerializer.instance);
    }
}
