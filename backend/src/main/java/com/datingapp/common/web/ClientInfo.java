package com.datingapp.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * Request metadata that services use for rate limiting and session records.
 *
 * <p>{@code ip} is the direct peer address. If the API is deployed behind a reverse proxy, configure
 * Spring's forwarded-header handling ({@code server.forward-headers-strategy}) so this is the client IP.
 */
public record ClientInfo(String ip, String userAgent) {

    private static final int MAX_USER_AGENT = 255;

    public static ClientInfo from(HttpServletRequest request) {
        String agent = request.getHeader(HttpHeaders.USER_AGENT);
        if (agent != null && agent.length() > MAX_USER_AGENT) {
            agent = agent.substring(0, MAX_USER_AGENT);
        }
        return new ClientInfo(request.getRemoteAddr(), agent);
    }
}
