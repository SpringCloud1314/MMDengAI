package com.monquiet.autogpt.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.entity.ProxyPoolRebuildLog;
import com.monquiet.autogpt.mapper.ProxyApiKeyPoolBindingMapper;
import com.monquiet.autogpt.mapper.ProxyPoolRebuildLogMapper;
import com.monquiet.autogpt.mapper.UserAccountMapper;
import com.monquiet.autogpt.entity.UserAccount;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ProxyPoolRebuildService {

    @Autowired
    private ProxyPoolBindingService proxyPoolBindingService;

    @Autowired
    private ProxyApiKeyService proxyApiKeyService;

    @Autowired
    private ProxyApiKeyPoolBindingMapper proxyApiKeyPoolBindingMapper;

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    @Autowired
    private ProxyLocalCacheService proxyLocalCacheService;

    @Autowired
    private ProxyPoolRebuildLogMapper proxyPoolRebuildLogMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Transactional
    public List<ProxyApiKeyPoolBinding> rebuildPool(Long merchantUserId,
                                                    Long proxyApiKeyId,
                                                    List<Long> userAccountIds,
                                                    String providerCode,
                                                    String reason,
                                                    String operatorType,
                                                    Long operatorId) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            throw new IllegalArgumentException("merchantUserId 和 proxyApiKeyId 不能为空");
        }
        if (CollectionUtils.isEmpty(userAccountIds)) {
            throw new IllegalArgumentException("userAccountIds 不能为空");
        }

        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(merchantUserId, proxyApiKeyId);
        List<ProxyApiKeyPoolBinding> oldBindings = proxyPoolBindingService.listActiveBindings(merchantUserId, proxyApiKeyId);
        List<Long> oldAccountIds = oldBindings.stream()
                .map(ProxyApiKeyPoolBinding::getUserAccountId)
                .distinct()
                .collect(Collectors.toList());

        List<ProxyApiKeyPoolBinding> newBindings = proxyPoolBindingService.assignInitialPool(
                merchantUserId,
                proxyApiKeyId,
                userAccountIds,
                providerCode
        );

        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, "HEALTHY");
        proxyLocalCacheService.invalidateBindings(merchantUserId, proxyApiKeyId);

        ProxyPoolRebuildLog log = new ProxyPoolRebuildLog();
        log.setMerchantUserId(merchantUserId);
        log.setProxyApiKeyId(key.getId());
        log.setActionType("REBUILD");
        log.setOldAccountIdsJson(toJson(oldAccountIds));
        log.setNewAccountIdsJson(toJson(userAccountIds));
        log.setTriggerReason(trimToNull(reason));
        log.setOperatorType(StringUtils.hasText(operatorType) ? operatorType : "MERCHANT");
        log.setOperatorId(operatorId != null ? operatorId : merchantUserId);
        proxyPoolRebuildLogMapper.insert(log);

        return newBindings;
    }

    public void markDegraded(Long merchantUserId, Long proxyApiKeyId, String reason) {
        updatePoolStatusWithLog(merchantUserId, proxyApiKeyId, "DEGRADED", reason);
    }

    public void markExhausted(Long merchantUserId, Long proxyApiKeyId, String reason) {
        updatePoolStatusWithLog(merchantUserId, proxyApiKeyId, "EXHAUSTED", reason);
    }

    public boolean autoRebuildIfPossible(Long merchantUserId,
                                         Long proxyApiKeyId,
                                         int desiredPoolSize,
                                         String reason) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            return false;
        }
        ProxyApiKey key = proxyApiKeyService.getById(merchantUserId, proxyApiKeyId);
        if (key == null) {
            return false;
        }
        String status = key.getPoolStatus();
        if (!"DEGRADED".equalsIgnoreCase(status) && !"EXHAUSTED".equalsIgnoreCase(status)) {
            return false;
        }
        int size = Math.max(desiredPoolSize, 1);
        List<Long> candidates = pickCandidateAccounts(merchantUserId, size);
        if (candidates.isEmpty()) {
            return false;
        }
        rebuildPool(merchantUserId,
                proxyApiKeyId,
                candidates,
                "codex",
                reason != null ? reason : "auto_rebuild",
                "SYSTEM",
                0L);
        return true;
    }

    public void evaluateDegraded(Long merchantUserId, Long proxyApiKeyId, int failureThreshold, String reason) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            return;
        }
        int threshold = Math.max(failureThreshold, 1);
        List<ProxyApiKeyPoolBinding> bindings = proxyApiKeyPoolBindingMapper.selectList(
                new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                        .eq(ProxyApiKeyPoolBinding::getMerchantUserId, merchantUserId)
                        .eq(ProxyApiKeyPoolBinding::getProxyApiKeyId, proxyApiKeyId)
                        .eq(ProxyApiKeyPoolBinding::getStatus, "ACTIVE")
        );
        if (bindings == null || bindings.isEmpty()) {
            return;
        }
        boolean allFailed = bindings.stream().allMatch(binding -> {
            Integer count = binding.getFailureCountWindow();
            return count != null && count >= threshold;
        });
        if (allFailed) {
            updatePoolStatusWithLog(merchantUserId, proxyApiKeyId, "DEGRADED", reason);
        }
    }

    private void updatePoolStatusWithLog(Long merchantUserId, Long proxyApiKeyId, String status, String reason) {
        if (merchantUserId == null || proxyApiKeyId == null || !StringUtils.hasText(status)) {
            return;
        }
        ProxyApiKey key = proxyApiKeyService.getById(merchantUserId, proxyApiKeyId);
        if (key == null) {
            return;
        }
        String currentStatus = key.getPoolStatus();
        if (status.equalsIgnoreCase(currentStatus)) {
            return;
        }
        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, status);

        ProxyPoolRebuildLog log = new ProxyPoolRebuildLog();
        log.setMerchantUserId(merchantUserId);
        log.setProxyApiKeyId(proxyApiKeyId);
        log.setActionType(status.toUpperCase());
        log.setOldAccountIdsJson(null);
        log.setNewAccountIdsJson(null);
        log.setTriggerReason(trimToNull(reason));
        log.setOperatorType("SYSTEM");
        log.setOperatorId(0L);
        proxyPoolRebuildLogMapper.insert(log);
    }

    private List<Long> pickCandidateAccounts(Long merchantUserId, int size) {
        List<Long> activeRuntimeIds = upstreamAccountRuntimeService.listActiveAccountIds(merchantUserId);
        List<UserAccount> accounts = userAccountMapper.selectList(
                new LambdaQueryWrapper<UserAccount>()
                        .eq(UserAccount::getUserId, merchantUserId)
                        .orderByDesc(UserAccount::getUpdatedAt)
                        .orderByDesc(UserAccount::getId)
        );
        if (accounts == null || accounts.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> result = new ArrayList<>();
        for (UserAccount account : accounts) {
            if (account == null || account.getId() == null) {
                continue;
            }
            if (!activeRuntimeIds.isEmpty() && !activeRuntimeIds.contains(account.getId())) {
                continue;
            }
            result.add(account.getId());
            if (result.size() >= size) {
                break;
            }
        }
        if (result.isEmpty() && !activeRuntimeIds.isEmpty()) {
            // fallback: if runtime filter was too strict, accept latest accounts
            for (UserAccount account : accounts) {
                if (account == null || account.getId() == null) {
                    continue;
                }
                result.add(account.getId());
                if (result.size() >= size) {
                    break;
                }
            }
        }
        return result;
    }

    private String toJson(List<Long> ids) {
        if (ids == null) {
            return null;
        }
        List<Long> safe = ids.isEmpty() ? Collections.emptyList() : ids;
        try {
            return objectMapper.writeValueAsString(safe);
        } catch (JsonProcessingException e) {
            return safe.toString();
        }
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
