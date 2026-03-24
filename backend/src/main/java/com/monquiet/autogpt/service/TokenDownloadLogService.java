package com.monquiet.autogpt.service;

import com.monquiet.autogpt.entity.TokenDownloadLog;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.TokenDownloadLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class TokenDownloadLogService {

    @Autowired
    private TokenDownloadLogMapper tokenDownloadLogMapper;

    public void logDownload(Long userId, UserAccount account, HttpServletRequest request) {
        if (userId == null || account == null) {
            return;
        }
        TokenDownloadLog log = new TokenDownloadLog();
        log.setUserId(userId);
        log.setAccountId(account.getId());
        log.setEmail(account.getEmail());
        if (request != null) {
            log.setIp(resolveClientIp(request));
            log.setUserAgent(request.getHeader("User-Agent"));
        }
        tokenDownloadLogMapper.insert(log);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            String[] parts = forwarded.split(",");
            if (parts.length > 0 && StringUtils.hasText(parts[0])) {
                return parts[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
