package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.SyncKeyStatusDTO;
import com.monquiet.autogpt.entity.UserSyncKey;
import com.monquiet.autogpt.mapper.UserSyncKeyMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
public class SyncKeyService {

    private static final int KEY_BYTES = 32;

    @Autowired
    private UserSyncKeyMapper userSyncKeyMapper;

    public String rotateKey(Long userId) {
        String rawKey = generateKey();
        String hash = sha256Hex(rawKey);
        String enc = EncryptionUtil.encrypt(rawKey);

        UserSyncKey existing = getByUserId(userId);
        if (existing == null) {
            UserSyncKey key = new UserSyncKey();
            key.setUserId(userId);
            key.setKeyHash(hash);
            key.setKeyEnc(enc);
            key.setStatus("ACTIVE");
            userSyncKeyMapper.insert(key);
        } else {
            existing.setKeyHash(hash);
            existing.setKeyEnc(enc);
            existing.setStatus("ACTIVE");
            existing.setLastUsedAt(null);
            existing.setLastUsedIp(null);
            existing.setLastUsedUa(null);
            userSyncKeyMapper.updateById(existing);
        }
        return rawKey;
    }

    public void disable(Long userId) {
        UserSyncKey existing = getByUserId(userId);
        if (existing == null) {
            return;
        }
        existing.setStatus("DISABLED");
        userSyncKeyMapper.updateById(existing);
    }

    public SyncKeyStatusDTO getStatus(Long userId) {
        UserSyncKey key = getByUserId(userId);
        if (key == null) {
            return SyncKeyStatusDTO.builder()
                    .enabled(false)
                    .build();
        }
        boolean enabled = key.getStatus() == null || "ACTIVE".equalsIgnoreCase(key.getStatus());
        return SyncKeyStatusDTO.builder()
                .enabled(enabled)
                .lastUsedAt(key.getLastUsedAt() != null ? key.getLastUsedAt().toString() : null)
                .lastUsedIp(key.getLastUsedIp())
                .lastUsedUa(key.getLastUsedUa())
                .build();
    }

    public Long resolveUserId(String rawKey, String ip, String ua) {
        if (!StringUtils.hasText(rawKey)) {
            return null;
        }
        String hash = sha256Hex(rawKey.trim());
        UserSyncKey key = userSyncKeyMapper.selectOne(new LambdaQueryWrapper<UserSyncKey>()
                .eq(UserSyncKey::getKeyHash, hash));
        if (key == null) {
            return null;
        }
        if (StringUtils.hasText(key.getStatus()) && !"ACTIVE".equalsIgnoreCase(key.getStatus())) {
            return null;
        }
        key.setLastUsedAt(LocalDateTime.now());
        key.setLastUsedIp(truncate(ip, 64));
        key.setLastUsedUa(truncate(ua, 256));
        userSyncKeyMapper.updateById(key);
        return key.getUserId();
    }

    private UserSyncKey getByUserId(Long userId) {
        return userSyncKeyMapper.selectOne(new LambdaQueryWrapper<UserSyncKey>()
                .eq(UserSyncKey::getUserId, userId));
    }

    private String generateKey() {
        byte[] bytes = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(bytes);
        String encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return "sk_" + encoded;
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("sync key hash failed", e);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
