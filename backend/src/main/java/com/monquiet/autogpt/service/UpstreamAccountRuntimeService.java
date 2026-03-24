package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.entity.UpstreamAccountRuntime;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.mapper.UpstreamAccountRuntimeMapper;
import com.monquiet.autogpt.mapper.ProxyApiKeyPoolBindingMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UpstreamAccountRuntimeService {

    @Autowired
    private UpstreamAccountRuntimeMapper upstreamAccountRuntimeMapper;

    @Autowired
    private ProxyApiKeyPoolBindingMapper proxyApiKeyPoolBindingMapper;

    public UpstreamAccountRuntime initIfAbsent(Long merchantUserId, Long userAccountId, String providerCode) {
        if (merchantUserId == null || userAccountId == null) {
            throw new IllegalArgumentException("merchantUserId 和 userAccountId 不能为空");
        }
        UpstreamAccountRuntime existing = getByUserAccountId(userAccountId);
        if (existing != null) {
            return existing;
        }

        UpstreamAccountRuntime runtime = new UpstreamAccountRuntime();
        runtime.setMerchantUserId(merchantUserId);
        runtime.setUserAccountId(userAccountId);
        runtime.setProviderCode(normalizeProviderCode(providerCode));
        runtime.setRuntimeStatus("ACTIVE");
        runtime.setHealthScore(100);
        runtime.setCurrentConcurrency(0);
        runtime.setCurrentKeyCount(0);
        runtime.setRecentSuccessCount(0);
        runtime.setRecentSoftFailCount(0);
        runtime.setRecentHardFailCount(0);
        runtime.setRecent429Count(0);
        runtime.setRecentTimeoutCount(0);
        upstreamAccountRuntimeMapper.insert(runtime);
        return runtime;
    }

    public List<UpstreamAccountRuntime> batchInitIfAbsent(Long merchantUserId, List<Long> userAccountIds, String providerCode) {
        if (userAccountIds == null || userAccountIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<UpstreamAccountRuntime> result = new ArrayList<>();
        for (Long userAccountId : userAccountIds) {
            result.add(initIfAbsent(merchantUserId, userAccountId, providerCode));
        }
        return result;
    }

    public UpstreamAccountRuntime getByUserAccountId(Long userAccountId) {
        if (userAccountId == null) {
            return null;
        }
        return upstreamAccountRuntimeMapper.selectOne(new LambdaQueryWrapper<UpstreamAccountRuntime>()
                .eq(UpstreamAccountRuntime::getUserAccountId, userAccountId)
                .last("LIMIT 1"));
    }

    public List<UpstreamAccountRuntime> listByMerchantUserId(Long merchantUserId) {
        if (merchantUserId == null) {
            return Collections.emptyList();
        }
        return upstreamAccountRuntimeMapper.selectList(new LambdaQueryWrapper<UpstreamAccountRuntime>()
                .eq(UpstreamAccountRuntime::getMerchantUserId, merchantUserId)
                .orderByDesc(UpstreamAccountRuntime::getUpdatedAt)
                .orderByDesc(UpstreamAccountRuntime::getId));
    }

    public List<UpstreamAccountRuntime> listByMerchantUserIdAndAccountIds(Long merchantUserId, List<Long> userAccountIds) {
        if (merchantUserId == null || userAccountIds == null || userAccountIds.isEmpty()) {
            return Collections.emptyList();
        }
        return upstreamAccountRuntimeMapper.selectList(new LambdaQueryWrapper<UpstreamAccountRuntime>()
                .eq(UpstreamAccountRuntime::getMerchantUserId, merchantUserId)
                .in(UpstreamAccountRuntime::getUserAccountId, userAccountIds)
                .orderByDesc(UpstreamAccountRuntime::getUpdatedAt)
                .orderByDesc(UpstreamAccountRuntime::getId));
    }

    public void markCooling(Long userAccountId, String reason, LocalDateTime coolingUntil) {
        UpstreamAccountRuntime runtime = getByUserAccountId(userAccountId);
        if (runtime == null) {
            return;
        }
        runtime.setRuntimeStatus("COOLING");
        runtime.setDisabledReason(trimToNull(reason));
        runtime.setCoolingUntil(coolingUntil);
        upstreamAccountRuntimeMapper.updateById(runtime);
    }

    public int recoverCoolingAccounts(LocalDateTime now) {
        LocalDateTime pivot = now != null ? now : LocalDateTime.now();
        LambdaUpdateWrapper<UpstreamAccountRuntime> update = new LambdaUpdateWrapper<>();
        update.eq(UpstreamAccountRuntime::getRuntimeStatus, "COOLING")
                .isNotNull(UpstreamAccountRuntime::getCoolingUntil)
                .le(UpstreamAccountRuntime::getCoolingUntil, pivot)
                .set(UpstreamAccountRuntime::getRuntimeStatus, "ACTIVE")
                .set(UpstreamAccountRuntime::getCoolingUntil, null)
                .set(UpstreamAccountRuntime::getDisabledReason, null);
        return upstreamAccountRuntimeMapper.update(null, update);
    }

    public List<Long> listActiveAccountIds(Long merchantUserId) {
        if (merchantUserId == null) {
            return Collections.emptyList();
        }
        LocalDateTime now = LocalDateTime.now();
        List<UpstreamAccountRuntime> runtimes = upstreamAccountRuntimeMapper.selectList(
                new LambdaQueryWrapper<UpstreamAccountRuntime>()
                        .eq(UpstreamAccountRuntime::getMerchantUserId, merchantUserId)
                        .eq(UpstreamAccountRuntime::getRuntimeStatus, "ACTIVE")
                        .and(wrapper -> wrapper.isNull(UpstreamAccountRuntime::getCoolingUntil)
                                .or()
                                .le(UpstreamAccountRuntime::getCoolingUntil, now))
        );
        if (runtimes == null || runtimes.isEmpty()) {
            return Collections.emptyList();
        }
        return runtimes.stream()
                .map(UpstreamAccountRuntime::getUserAccountId)
                .distinct()
                .collect(Collectors.toList());
    }

    public void refreshCurrentKeyCount(Long merchantUserId, List<Long> userAccountIds) {
        if (merchantUserId == null || userAccountIds == null || userAccountIds.isEmpty()) {
            return;
        }
        Set<Long> distinctIds = userAccountIds.stream()
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        if (distinctIds.isEmpty()) {
            return;
        }

        List<ProxyApiKeyPoolBinding> bindings = proxyApiKeyPoolBindingMapper.selectList(
                new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                        .eq(ProxyApiKeyPoolBinding::getMerchantUserId, merchantUserId)
                        .in(ProxyApiKeyPoolBinding::getUserAccountId, distinctIds)
                        .in(ProxyApiKeyPoolBinding::getStatus, List.of("ACTIVE", "COOLING", "DRAINING"))
        );

        Map<Long, Integer> counts = new LinkedHashMap<>();
        for (Long userAccountId : distinctIds) {
            counts.put(userAccountId, 0);
        }
        for (ProxyApiKeyPoolBinding binding : bindings) {
            Long userAccountId = binding.getUserAccountId();
            if (userAccountId == null) {
                continue;
            }
            counts.put(userAccountId, counts.getOrDefault(userAccountId, 0) + 1);
        }

        List<UpstreamAccountRuntime> runtimes = upstreamAccountRuntimeMapper.selectList(
                new LambdaQueryWrapper<UpstreamAccountRuntime>()
                        .eq(UpstreamAccountRuntime::getMerchantUserId, merchantUserId)
                        .in(UpstreamAccountRuntime::getUserAccountId, distinctIds)
        );
        for (UpstreamAccountRuntime runtime : runtimes) {
            Integer currentKeyCount = counts.getOrDefault(runtime.getUserAccountId(), 0);
            if (runtime.getCurrentKeyCount() != null && runtime.getCurrentKeyCount().equals(currentKeyCount)) {
                continue;
            }
            runtime.setCurrentKeyCount(currentKeyCount);
            upstreamAccountRuntimeMapper.updateById(runtime);
        }
    }

    private String normalizeProviderCode(String providerCode) {
        if (!StringUtils.hasText(providerCode)) {
            return "codex";
        }
        return providerCode.trim();
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
