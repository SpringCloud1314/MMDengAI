package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.SyncAccountDTO;
import com.monquiet.autogpt.entity.SyncAccount;
import com.monquiet.autogpt.mapper.SyncAccountMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class SyncAccountService {

    @Autowired
    private SyncAccountMapper syncAccountMapper;

    public int upsertAccounts(Long userId, List<SyncAccountDTO> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (SyncAccountDTO dto : accounts) {
            if (dto == null || !StringUtils.hasText(dto.getEmail())) {
                continue;
            }
            if (upsertAccount(userId, dto)) {
                count++;
            }
        }
        return count;
    }

    public List<SyncAccountDTO> listAccounts(Long userId) {
        List<SyncAccount> records = syncAccountMapper.selectList(new LambdaQueryWrapper<SyncAccount>()
                .eq(SyncAccount::getUserId, userId)
                .orderByDesc(SyncAccount::getCreatedAt));
        List<SyncAccountDTO> result = new ArrayList<>();
        for (SyncAccount record : records) {
            String password = record.getPasswordEnc() != null ? EncryptionUtil.decrypt(record.getPasswordEnc()) : null;
            String createdAt = record.getCreatedAt() != null ? record.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null;
            result.add(SyncAccountDTO.builder()
                    .email(record.getEmail())
                    .password(password)
                    .status(record.getStatus())
                    .createdAt(createdAt)
                    .build());
        }
        return result;
    }

    private boolean upsertAccount(Long userId, SyncAccountDTO dto) {
        String email = dto.getEmail().trim();
        SyncAccount existing = syncAccountMapper.selectOne(new LambdaQueryWrapper<SyncAccount>()
                .eq(SyncAccount::getUserId, userId)
                .eq(SyncAccount::getEmail, email));

        LocalDateTime incomingCreatedAt = parseCreatedAt(dto.getCreatedAt());
        String incomingStatus = StringUtils.hasText(dto.getStatus()) ? dto.getStatus().trim() : null;
        String incomingPasswordEnc = StringUtils.hasText(dto.getPassword())
                ? EncryptionUtil.encrypt(dto.getPassword().trim())
                : null;

        if (existing == null) {
            SyncAccount record = new SyncAccount();
            record.setUserId(userId);
            record.setEmail(email);
            record.setPasswordEnc(incomingPasswordEnc);
            record.setStatus(incomingStatus);
            record.setSource("sync");
            record.setCreatedAt(incomingCreatedAt != null ? incomingCreatedAt : LocalDateTime.now());
            syncAccountMapper.insert(record);
            return true;
        }

        boolean shouldUpdate = false;
        if (StringUtils.hasText(incomingStatus)) {
            if ("注册完成".equals(incomingStatus) && !"注册完成".equals(existing.getStatus())) {
                shouldUpdate = true;
            }
        }

        if (!shouldUpdate && incomingCreatedAt != null && existing.getCreatedAt() != null) {
            if (incomingCreatedAt.isAfter(existing.getCreatedAt())) {
                shouldUpdate = true;
            }
        }

        if (!shouldUpdate && StringUtils.hasText(incomingPasswordEnc) && !StringUtils.hasText(existing.getPasswordEnc())) {
            shouldUpdate = true;
        }

        if (shouldUpdate) {
            if (incomingPasswordEnc != null) {
                existing.setPasswordEnc(incomingPasswordEnc);
            }
            if (incomingStatus != null) {
                existing.setStatus(incomingStatus);
            }
            if (incomingCreatedAt != null) {
                existing.setCreatedAt(incomingCreatedAt);
            }
            syncAccountMapper.updateById(existing);
        }
        return shouldUpdate;
    }

    private LocalDateTime parseCreatedAt(String createdAt) {
        if (!StringUtils.hasText(createdAt)) {
            return null;
        }
        String value = createdAt.trim();
        try {
            Instant instant = Instant.parse(value);
            return LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (Exception ignored) {
        }
        return null;
    }
}
