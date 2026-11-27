package com.datingapp.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.UUID;

/**
 * Re-checks on every admin request that the admin still exists and is ACTIVE, so disabling an admin takes
 * effect at once instead of when their 2-hour token expires.
 */
@Configuration
class AdminAccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final AdminAccountService admins;

    AdminAccessInterceptor(AdminAccountService admins) {
        this.admins = admins;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**").excludePathPatterns("/api/v1/admin/auth/login");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            admins.requireActive(UUID.fromString(jwt.getName()));
        }
        return true;
    }
}
