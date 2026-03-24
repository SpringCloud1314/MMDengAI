package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.entity.UserSession;
import com.monquiet.autogpt.mapper.UserSessionMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class UserSessionService {

    @Autowired
    private UserSessionMapper userSessionMapper;

    @Value("${app.auth.session-days:30}")
    private int sessionDays;

    public String createSession(Long userId, HttpServletRequest request) {
        if (userId == null) {
            return null;
        }
        UserSession session = new UserSession();
        session.setUserId(userId);
        session.setToken(UUID.randomUUID().toString().replace("-", ""));
        session.setExpiresAt(LocalDateTime.now().plusDays(sessionDays));
        if (request != null) {
            session.setUserAgent(trimTo(request.getHeader("User-Agent"), 256));
            session.setRequestIp(getIp(request));
        }
        userSessionMapper.insert(session);
        return session.getToken();
    }

    public Long resolveUserId(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        LambdaQueryWrapper<UserSession> query = new LambdaQueryWrapper<>();
        query.eq(UserSession::getToken, token);
        UserSession session = userSessionMapper.selectOne(query);
        if (session == null) {
            return null;
        }
        if (session.getExpiresAt() != null && session.getExpiresAt().isBefore(LocalDateTime.now())) {
            LambdaQueryWrapper<UserSession> delete = new LambdaQueryWrapper<>();
            delete.eq(UserSession::getId, session.getId());
            userSessionMapper.delete(delete);
            return null;
        }
        return session.getUserId();
    }

    public void revoke(String token) {
        if (!StringUtils.hasText(token)) {
            return;
        }
        LambdaQueryWrapper<UserSession> delete = new LambdaQueryWrapper<>();
        delete.eq(UserSession::getToken, token);
        userSessionMapper.delete(delete);
    }

    private String trimTo(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private String getIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            String first = forwarded.split(",")[0].trim();
            if (StringUtils.hasText(first)) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }
}
