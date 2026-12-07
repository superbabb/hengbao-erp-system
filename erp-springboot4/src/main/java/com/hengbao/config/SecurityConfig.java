package com.hengbao.config;

import com.hengbao.system.AuthenticationService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 配置无状态身份认证、方法权限校验及认证失败响应。
 * @author pigzhu
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    /**
     * 配置账号密码校验使用的编码器。
     * @return BCrypt 密码编码器
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 配置无状态认证链及访问失败响应，放行登录和错误分发。
     * @param http Spring Security 配置构建器
     * @param authentication 处理令牌认证的服务
     * @return 构建完成的安全过滤链
     * @throws Exception 安全过滤链构建失败
     */
    @Bean
    SecurityFilterChain security(HttpSecurity http, AuthenticationService authentication) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(request -> request
                        .requestMatchers(HttpMethod.POST, "/login").permitAll()
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, exception) ->
                                failure(response, 401, "认证失败，无法访问系统资源"))
                        .accessDeniedHandler((request, response, exception) ->
                                failure(response, 403, "没有访问权限，请联系管理员")))
                .addFilterBefore(new SessionFilter(authentication), AnonymousAuthenticationFilter.class)
                .build();
    }

    /**
     * 向 HTTP 200 响应写入带业务错误码的 JSON。
     * @param response 待写入的 HTTP 响应
     * @param code 业务错误码
     * @param message 错误提示消息
     * @throws IOException 写入响应失败
     */
    private static void failure(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.getWriter().write("""
                {"code":%d,"msg":"%s"}""".formatted(code, message));
    }

    /**
     * 读取请求中的会话令牌，并将认证后的用户写入安全上下文。
     * @author pigzhu
     */
    private static final class SessionFilter extends OncePerRequestFilter {
        private final AuthenticationService authentication;

        /**
         * 创建请求级会话认证过滤器。
         * @param authentication 处理令牌认证的服务
         */
        private SessionFilter(AuthenticationService authentication) {
            this.authentication = authentication;
        }

        /**
         * 认证非登录请求的 Authorization 头，并为有效用户设置安全上下文。
         * @param request 当前 HTTP 请求
         * @param response 当前 HTTP 响应
         * @param chain 后续过滤链
         * @throws ServletException 过滤链处理请求失败
         * @throws IOException 过滤链读写失败
         */
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && !("POST".equals(request.getMethod()) && "/login".equals(request.getServletPath()))) {
                var user = authentication.authenticate(header);
                if (user != null) {
                    var context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
                    SecurityContextHolder.setContext(context);
                }
            }
            chain.doFilter(request, response);
        }
    }
}
