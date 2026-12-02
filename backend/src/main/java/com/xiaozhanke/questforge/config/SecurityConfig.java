package com.xiaozhanke.questforge.config;

import com.xiaozhanke.questforge.config.properties.CorsProperties;
import com.xiaozhanke.questforge.security.filter.CaffeineAuthorityRefreshFilter;
import com.xiaozhanke.questforge.security.user.UserAuthorityCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
import org.springframework.boot.web.server.Cookie;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Collections;
import java.util.List;

/**
 * Spring Security 7.2 安全配置：
 * 基于有状态 Session + HttpOnly Cookie（Spring Session JDBC）+ SPA CSRF（XSRF-TOKEN）构建单条统一过滤链。
 *
 * @author xiaozhanke
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({CorsProperties.class, ServerProperties.class})
@RequiredArgsConstructor
public class SecurityConfig {

    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;
    private final CorsProperties corsProperties;
    private final UserAuthorityCacheService userAuthorityCacheService;

    /**
     * 配置统一安全过滤链
     */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            HttpSessionSecurityContextRepository securityContextRepository) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/auth/session").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/logout").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .csrf(CsrfConfigurer::spa)
                .headers(headers -> headers
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::disable)
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("frame-ancestors 'self'")
                        )
                )
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                )
                .addFilterAfter(
                        new CaffeineAuthorityRefreshFilter(userAuthorityCacheService),
                        SecurityContextHolderFilter.class
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                );

        return http.build();
    }

    /**
     * 暴露认证管理器供登录控制器调用
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    /**
     * 暴露基于 HttpSession 的安全上下文仓储，供登录建立会话与过滤链读取共用
     */
    @Bean
    public HttpSessionSecurityContextRepository httpSessionSecurityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * 将 {@code server.servlet.session.cookie.*} 配置同步至 Spring Session 的 Cookie 序列化器，
     * 确保 MockMvc 测试环境与嵌入式容器下均下发一致的 {@code QUEST_FORGE_SESSION} Cookie 属性。
     */
    @Bean
    public DefaultCookieSerializerCustomizer sessionCookieSerializerCustomizer(ServerProperties serverProperties) {
        return cookieSerializer -> {
            Cookie cookie = serverProperties.getServlet().getSession().getCookie();
            if (cookie.getName() != null) {
                cookieSerializer.setCookieName(cookie.getName());
            }
            if (cookie.getDomain() != null) {
                cookieSerializer.setDomainName(cookie.getDomain());
            }
            if (cookie.getPath() != null) {
                cookieSerializer.setCookiePath(cookie.getPath());
            }
            if (cookie.getHttpOnly() != null) {
                cookieSerializer.setUseHttpOnlyCookie(cookie.getHttpOnly());
            }
            if (cookie.getSecure() != null) {
                cookieSerializer.setUseSecureCookie(cookie.getSecure());
            }
            if (cookie.getMaxAge() != null) {
                cookieSerializer.setCookieMaxAge(Math.toIntExact(cookie.getMaxAge().getSeconds()));
            }
            if (cookie.getSameSite() != null) {
                cookieSerializer.setSameSite(cookie.getSameSite().attributeValue());
            }
            if (cookie.getPartitioned() != null) {
                cookieSerializer.setPartitioned(cookie.getPartitioned());
            }
        };
    }

    /**
     * 配置密码编码器（基于 {@link PasswordEncoderFactories}，默认采用 bcrypt 并兼容多算法前缀校验）
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * 配置全局 CORS 策略，由 {@code app.security.cors.allowed-origins} 统一控制
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.getAllowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Collections.singletonList("*"));
        configuration.setExposedHeaders(List.of("Content-Disposition"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

}
