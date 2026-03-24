package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.SyncImportLogDTO;
import com.monquiet.autogpt.dto.SyncImportRequest;
import com.monquiet.autogpt.dto.SyncImportResult;
import com.monquiet.autogpt.entity.SyncAccount;
import com.monquiet.autogpt.entity.SyncImportLog;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.SyncImportLogMapper;
import com.monquiet.autogpt.mapper.SyncAccountMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SyncImportService {

    @Autowired
    private SyncAccountMapper syncAccountMapper;

    @Autowired
    private SyncImportLogMapper syncImportLogMapper;

    @Autowired
    private UserAccountService userAccountService;

    public SyncImportResult importToAccounts(Long userId, SyncImportRequest request) {
        List<SyncAccount> syncAccounts = loadSyncAccounts(userId, request);
        int imported = 0;
        int skipped = 0;
        int conflicts = 0;
        if (syncAccounts.isEmpty()) {
            SyncImportResult empty = SyncImportResult.builder()
                    .imported(0)
                    .skipped(0)
                    .conflicts(0)
                    .build();
            writeLog(userId, request, empty);
            return empty;
        }

        for (SyncAccount record : syncAccounts) {
            if (record == null || !StringUtils.hasText(record.getEmail())) {
                skipped++;
                continue;
            }
            String email = record.getEmail().trim();
            UserAccount existing = userAccountService.getAccountByEmail(userId, email);
            if (existing != null) {
                conflicts++;
                continue;
            }
            if (!StringUtils.hasText(record.getPasswordEnc())) {
                skipped++;
                continue;
            }
            String password;
            try {
                password = EncryptionUtil.decrypt(record.getPasswordEnc());
            } catch (Exception ex) {
                skipped++;
                continue;
            }
            userAccountService.saveSyncAccount(userId, email, password, record.getStatus());
            imported++;
        }

        SyncImportResult result = SyncImportResult.builder()
                .imported(imported)
                .skipped(skipped)
                .conflicts(conflicts)
                .build();
        writeLog(userId, request, result);
        return result;
    }

    private List<SyncAccount> loadSyncAccounts(Long userId, SyncImportRequest request) {
        LambdaQueryWrapper<SyncAccount> query = new LambdaQueryWrapper<>();
        query.eq(SyncAccount::getUserId, userId);
        boolean importAll = request == null || Boolean.TRUE.equals(request.getImportAll())
                || request.getEmails() == null || request.getEmails().isEmpty();
        if (!importAll) {
            Set<String> normalized = new HashSet<>();
            for (String email : request.getEmails()) {
                if (StringUtils.hasText(email)) {
                    normalized.add(email.trim());
                }
            }
            if (normalized.isEmpty()) {
                return new ArrayList<>();
            }
            query.in(SyncAccount::getEmail, normalized);
        }
        return syncAccountMapper.selectList(query);
    }

    private void writeLog(Long userId, SyncImportRequest request, SyncImportResult result) {
        if (userId == null || result == null) {
            return;
        }
        SyncImportLog log = new SyncImportLog();
        log.setUserId(userId);
        log.setImportedCount(result.getImported());
        log.setSkippedCount(result.getSkipped());
        log.setConflictCount(result.getConflicts());
        boolean importAll = request == null || Boolean.TRUE.equals(request.getImportAll())
                || request.getEmails() == null || request.getEmails().isEmpty();
        log.setImportAll(importAll ? 1 : 0);
        if (request != null && request.getEmails() != null && !request.getEmails().isEmpty()) {
            List<String> normalized = new ArrayList<>();
            for (String email : request.getEmails()) {
                if (StringUtils.hasText(email)) {
                    normalized.add(email.trim());
                }
            }
            if (!normalized.isEmpty()) {
                log.setRequestedEmails(String.join(",", normalized));
            }
        }
        syncImportLogMapper.insert(log);
    }

    public List<SyncImportLogDTO> listLogs(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<SyncImportLog> logs = syncImportLogMapper.selectList(new LambdaQueryWrapper<SyncImportLog>()
                .eq(SyncImportLog::getUserId, userId)
                .orderByDesc(SyncImportLog::getCreatedAt)
                .last("LIMIT " + safeLimit));
        return logs.stream().map(log -> SyncImportLogDTO.builder()
                .id(log.getId())
                .imported(log.getImportedCount() != null ? log.getImportedCount() : 0)
                .skipped(log.getSkippedCount() != null ? log.getSkippedCount() : 0)
                .conflicts(log.getConflictCount() != null ? log.getConflictCount() : 0)
                .requestedEmails(log.getRequestedEmails())
                .importAll(log.getImportAll() != null && log.getImportAll() == 1)
                .createdAt(log.getCreatedAt() != null ? log.getCreatedAt().toString() : null)
                .build()).collect(Collectors.toList());
    }
}
