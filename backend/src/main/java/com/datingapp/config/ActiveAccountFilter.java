package com.datingapp.config;

import com.datingapp.common.exception.ErrorCode;
import com.datingapp.profile.ActivityTracker;
import com.datingapp.user.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Rejects user access tokens whose account is no longer ACTIVE (suspended, banned, deactivated or deleted)
 * with 401, so those actions take effect immediately rather than when the 15-minute token expires.
 * Added to the user filter chain after bearer-token authentication; one primary-key lookup per request.
 * Also records the person's last activity (throttled), for the "Active today" label.
 */
class ActiveAccountFilter extends OncePerRequestFilter {

    private final UserService users;
    private final ActivityTracker activity;
    private final JsonSecurityErrorHandler errors;

    ActiveAccountFilter(UserService users, ActivityTracker activity, JsonSecurityErrorHandler errors) {
        this.users = users;
        this.activity = activity;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            if (!mayUseApi(jwt.getName())) {
                SecurityContextHolder.clearContext();
                errors.write(response, ErrorCode.UNAUTHORIZED);
                return;
            }
            activity.touch(UUID.fromString(jwt.getName()));
        }
        chain.doFilter(request, response);
    }

    private boolean mayUseApi(String subject) {
        try {
            return users.mayUseApi(UUID.fromString(subject));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
