package com.chipin.chipin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final SessionAuthInterceptor sessionAuthInterceptor;

    private final AdminAuthInterceptor adminAuthInterceptor;

    public WebConfig(SessionAuthInterceptor sessionAuthInterceptor, AdminAuthInterceptor adminAuthInterceptor) {
        this.adminAuthInterceptor = adminAuthInterceptor;
        this.sessionAuthInterceptor = sessionAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sessionAuthInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/login", "/register", "/forgot-password", "/reset-password", "/logout", "/error",
                        "/css/**", "/js/**", "/images/**", "/webjars/**",
                        "/admin/**", "/anomalies/*/**");
        registry.addInterceptor(adminAuthInterceptor)
                .addPathPatterns("/admin/**", "/anomalies/*/**")
                .excludePathPatterns("/admin/login");
    }
}