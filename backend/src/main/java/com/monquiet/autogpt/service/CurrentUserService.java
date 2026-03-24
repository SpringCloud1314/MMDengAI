package com.monquiet.autogpt.service;

import com.monquiet.autogpt.config.AuthConfigProperties;
import com.monquiet.autogpt.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class CurrentUserService {

    @Autowired
    private AuthConfigProperties authConfigProperties;

    @Autowired
    private UserSessionService userSessionService;

    public Long getCurrentUserId() {
        return resolveUserId(Boolean.TRUE.equals(authConfigProperties.getRequireHeader()));
    }

    public Long getRequiredUserId() {
        return resolveUserId(true);
    }

    private Long resolveUserId(boolean requireHeaderOverride) {
        Long mockUserId = authConfigProperties.getMockUserId();
        HttpServletRequest request = getRequest();
        if (request == null) {
            if (requireHeaderOverride) {
                throw new UnauthorizedException("未登录");
            }
            return mockUserId;
        }

        String token = getTokenFromRequest(request);
        if (StringUtils.hasText(token)) {
            Long userId = userSessionService.resolveUserId(token);
            if (userId != null) {
                return userId;
            }
            if (requireHeaderOverride) {
                throw new UnauthorizedException("登录已过期");
            }
        }

        if (!Boolean.TRUE.equals(authConfigProperties.getAllowUserIdHeader())) {
            if (requireHeaderOverride) {
                throw new UnauthorizedException("未登录");
            }
            return mockUserId;
        }

        String header = request.getHeader("X-User-Id");
        if (!StringUtils.hasText(header)) {
            if (requireHeaderOverride) {
                throw new UnauthorizedException("未登录");
            }
            return mockUserId;
        }

        try {
            return Long.parseLong(header.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("用户身份信息格式错误");
        }
    }

    public HttpServletRequest getRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    public String getTokenFromRequest(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String auth = request.getHeader("Authorization");
        if (StringUtils.hasText(auth) && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return null;
    }
}
