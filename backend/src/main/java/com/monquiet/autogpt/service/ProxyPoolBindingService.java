package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.ProxyApiKeyPoolBindingMapper;
import com.monquiet.autogpt.mapper.UserAccountMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ProxyPoolBindingService {

    @Autowired
    private ProxyApiKeyPoolBindingMapper proxyApiKeyPoolBindingMapper;

    @Autowired
    private ProxyApiKeyService proxyApiKeyService;

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    @Autowired
    private ProxyLocalCacheService proxyLocalCacheService;

    @Transactional
    public List<ProxyApiKeyPoolBinding> assignInitialPool(Long merchantUserId,
                                                          Long proxyApiKeyId,
                                                          List<Long> userAccountIds,
                                                          String providerCode) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            throw new IllegalArgumentException("merchantUserId 和 proxyApiKeyId 不能为空");
        }
        if (CollectionUtils.isEmpty(userAccountIds)) {
            throw new IllegalArgumentException("userAccountIds 不能为空");
        }

        List<Long> normalizedAccountIds = normalizeDistinctAccountIds(userAccountIds);
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(merchantUserId, proxyApiKeyId);
        List<UserAccount> ownedAccounts = loadOwnedAccounts(merchantUserId, normalizedAccountIds);
        if (ownedAccounts.size() != new HashSet<>(normalizedAccountIds).size()) {
            throw new IllegalArgumentException("存在不属于当前商家的账号，无法绑定子池");
        }

        List<ProxyApiKeyPoolBinding> existingBindings = listActiveBindings(merchantUserId, proxyApiKeyId);
        List<Long> affectedAccountIds = new ArrayList<>(existingBindings.stream()
                .map(ProxyApiKeyPoolBinding::getUserAccountId)
                .filter(id -> id != null)
                .toList());

        deactivateExistingBindings(proxyApiKeyId);

        String actualProviderCode = normalizeProviderCode(providerCode);
        List<ProxyApiKeyPoolBinding> bindings = new ArrayList<>();
        for (int i = 0; i < normalizedAccountIds.size(); i++) {
            Long userAccountId = normalizedAccountIds.get(i);
            ProxyApiKeyPoolBinding binding = new ProxyApiKeyPoolBinding();
            binding.setProxyApiKeyId(key.getId());
            binding.setMerchantUserId(merchantUserId);
            binding.setUserAccountId(userAccountId);
            binding.setProviderCode(actualProviderCode);
            binding.setBindingRole(resolveRole(i));
            binding.setPriority(resolvePriority(i));
            binding.setStatus("ACTIVE");
            binding.setStickyWeight(100);
            binding.setFailureCountWindow(0);
            binding.setAssignedAt(LocalDateTime.now());
            proxyApiKeyPoolBindingMapper.insert(binding);
            bindings.add(binding);
        }

        affectedAccountIds.addAll(normalizedAccountIds);
        upstreamAccountRuntimeService.batchInitIfAbsent(merchantUserId, normalizedAccountIds, actualProviderCode);
        upstreamAccountRuntimeService.refreshCurrentKeyCount(merchantUserId, affectedAccountIds);
        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, "HEALTHY");
        proxyLocalCacheService.invalidateBindings(merchantUserId, proxyApiKeyId);
        return bindings;
    }

    public List<ProxyApiKeyPoolBinding> listActiveBindings(Long merchantUserId, Long proxyApiKeyId) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            return Collections.emptyList();
        }
        proxyApiKeyService.requireOwnedKey(merchantUserId, proxyApiKeyId);
        return proxyApiKeyPoolBindingMapper.selectList(new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                .eq(ProxyApiKeyPoolBinding::getMerchantUserId, merchantUserId)
                .eq(ProxyApiKeyPoolBinding::getProxyApiKeyId, proxyApiKeyId)
                .in(ProxyApiKeyPoolBinding::getStatus, List.of("ACTIVE", "COOLING", "DRAINING"))
                .orderByDesc(ProxyApiKeyPoolBinding::getPriority)
                .orderByAsc(ProxyApiKeyPoolBinding::getId));
    }

    public List<ProxyApiKeyPoolBinding> listAllActiveBindings(Long merchantUserId) {
        if (merchantUserId == null) {
            return Collections.emptyList();
        }
        return proxyApiKeyPoolBindingMapper.selectList(new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                .eq(ProxyApiKeyPoolBinding::getMerchantUserId, merchantUserId)
                .in(ProxyApiKeyPoolBinding::getStatus, List.of("ACTIVE", "COOLING", "DRAINING"))
                .orderByAsc(ProxyApiKeyPoolBinding::getProxyApiKeyId)
                .orderByDesc(ProxyApiKeyPoolBinding::getPriority)
                .orderByAsc(ProxyApiKeyPoolBinding::getId));
    }

    @Transactional
    public List<ProxyApiKeyPoolBinding> bindAccounts(Long merchantUserId,
                                                     Long proxyApiKeyId,
                                                     List<Long> userAccountIds,
                                                     String providerCode) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            throw new IllegalArgumentException("merchantUserId 和 proxyApiKeyId 不能为空");
        }
        if (CollectionUtils.isEmpty(userAccountIds)) {
            throw new IllegalArgumentException("userAccountIds 不能为空");
        }
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(merchantUserId, proxyApiKeyId);
        List<Long> normalizedAccountIds = normalizeDistinctAccountIds(userAccountIds);
        List<UserAccount> ownedAccounts = loadOwnedAccounts(merchantUserId, normalizedAccountIds);
        if (ownedAccounts.size() != new HashSet<>(normalizedAccountIds).size()) {
            throw new IllegalArgumentException("存在不属于当前商家的账号，无法绑定子池");
        }

        List<ProxyApiKeyPoolBinding> activeBindings = listActiveBindings(merchantUserId, proxyApiKeyId);
        Set<Long> existingAccountIds = activeBindings.stream()
                .map(ProxyApiKeyPoolBinding::getUserAccountId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        String actualProviderCode = normalizeProviderCode(providerCode);
        int minPriority = activeBindings.stream()
                .map(ProxyApiKeyPoolBinding::getPriority)
                .filter(priority -> priority != null)
                .min(Integer::compareTo)
                .orElse(110);

        List<Long> insertedAccountIds = new ArrayList<>();
        int appendIndex = 0;
        for (Long userAccountId : normalizedAccountIds) {
            if (existingAccountIds.contains(userAccountId)) {
                continue;
            }
            ProxyApiKeyPoolBinding binding = new ProxyApiKeyPoolBinding();
            binding.setProxyApiKeyId(key.getId());
            binding.setMerchantUserId(merchantUserId);
            binding.setUserAccountId(userAccountId);
            binding.setProviderCode(actualProviderCode);
            binding.setBindingRole(resolveAppendRole(activeBindings.size() + appendIndex));
            binding.setPriority(resolveAppendPriority(minPriority, appendIndex));
            binding.setStatus("ACTIVE");
            binding.setStickyWeight(100);
            binding.setFailureCountWindow(0);
            binding.setAssignedAt(LocalDateTime.now());
            proxyApiKeyPoolBindingMapper.insert(binding);
            insertedAccountIds.add(userAccountId);
            appendIndex++;
        }

        if (!insertedAccountIds.isEmpty()) {
            upstreamAccountRuntimeService.batchInitIfAbsent(merchantUserId, insertedAccountIds, actualProviderCode);
            upstreamAccountRuntimeService.refreshCurrentKeyCount(merchantUserId, insertedAccountIds);
        }
        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, "HEALTHY");
        proxyLocalCacheService.invalidateBindings(merchantUserId, proxyApiKeyId);
        return listActiveBindings(merchantUserId, proxyApiKeyId);
    }

    @Transactional
    public ProxyApiKeyPoolBinding updateBinding(Long merchantUserId,
                                                Long proxyApiKeyId,
                                                Long bindingId,
                                                String providerCode,
                                                String bindingRole,
                                                Integer priority,
                                                Integer stickyWeight,
                                                String status) {
        ProxyApiKeyPoolBinding binding = requireOwnedBinding(merchantUserId, proxyApiKeyId, bindingId);
        if (StringUtils.hasText(providerCode)) {
            binding.setProviderCode(normalizeProviderCode(providerCode));
        }
        if (StringUtils.hasText(bindingRole)) {
            binding.setBindingRole(normalizeBindingRole(bindingRole));
        }
        if (priority != null) {
            binding.setPriority(priority);
        }
        if (stickyWeight != null) {
            binding.setStickyWeight(Math.max(stickyWeight, 0));
        }
        if (StringUtils.hasText(status)) {
            binding.setStatus(normalizeEditableStatus(status));
        }
        proxyApiKeyPoolBindingMapper.updateById(binding);
        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, "HEALTHY");
        proxyLocalCacheService.invalidateBindings(merchantUserId, proxyApiKeyId);
        return binding;
    }

    @Transactional
    public List<ProxyApiKeyPoolBinding> removeBinding(Long merchantUserId, Long proxyApiKeyId, Long bindingId) {
        ProxyApiKeyPoolBinding binding = requireOwnedBinding(merchantUserId, proxyApiKeyId, bindingId);
        binding.setStatus("REMOVED");
        binding.setUnassignedAt(LocalDateTime.now());
        proxyApiKeyPoolBindingMapper.updateById(binding);
        upstreamAccountRuntimeService.refreshCurrentKeyCount(merchantUserId, List.of(binding.getUserAccountId()));
        List<ProxyApiKeyPoolBinding> activeBindings = listActiveBindings(merchantUserId, proxyApiKeyId);
        proxyApiKeyService.updatePoolStatus(merchantUserId, proxyApiKeyId, activeBindings.isEmpty() ? "EXHAUSTED" : "HEALTHY");
        proxyLocalCacheService.invalidateBindings(merchantUserId, proxyApiKeyId);
        return activeBindings;
    }

    private void deactivateExistingBindings(Long proxyApiKeyId) {
        List<ProxyApiKeyPoolBinding> existingBindings = proxyApiKeyPoolBindingMapper.selectList(new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                .eq(ProxyApiKeyPoolBinding::getProxyApiKeyId, proxyApiKeyId)
                .in(ProxyApiKeyPoolBinding::getStatus, List.of("ACTIVE", "COOLING", "DRAINING")));
        LocalDateTime now = LocalDateTime.now();
        for (ProxyApiKeyPoolBinding binding : existingBindings) {
            binding.setStatus("REMOVED");
            binding.setUnassignedAt(now);
            proxyApiKeyPoolBindingMapper.updateById(binding);
        }
    }

    private List<UserAccount> loadOwnedAccounts(Long merchantUserId, List<Long> userAccountIds) {
        Set<Long> distinctIds = new HashSet<>(userAccountIds);
        return userAccountMapper.selectList(new LambdaQueryWrapper<UserAccount>()
                .eq(UserAccount::getUserId, merchantUserId)
                .in(UserAccount::getId, distinctIds));
    }

    private String normalizeProviderCode(String providerCode) {
        if (!StringUtils.hasText(providerCode)) {
            return "codex";
        }
        return providerCode.trim();
    }

    private String resolveRole(int index) {
        if (index == 0) {
            return "PRIMARY";
        }
        if (index == 1) {
            return "SECONDARY";
        }
        return "HOT_STANDBY";
    }

    private int resolvePriority(int index) {
        if (index == 0) {
            return 100;
        }
        if (index == 1) {
            return 90;
        }
        return 80 - index;
    }

    private List<Long> normalizeDistinctAccountIds(List<Long> userAccountIds) {
        return new ArrayList<>(new LinkedHashSet<>(userAccountIds.stream()
                .filter(id -> id != null)
                .toList()));
    }

    private String resolveAppendRole(int index) {
        if (index <= 0) {
            return "PRIMARY";
        }
        if (index == 1) {
            return "SECONDARY";
        }
        return "HOT_STANDBY";
    }

    private int resolveAppendPriority(int minPriority, int appendIndex) {
        int base = minPriority > 0 ? minPriority : 100;
        return base - ((appendIndex + 1) * 10);
    }

    private ProxyApiKeyPoolBinding requireOwnedBinding(Long merchantUserId, Long proxyApiKeyId, Long bindingId) {
        if (merchantUserId == null || proxyApiKeyId == null || bindingId == null) {
            throw new IllegalArgumentException("绑定信息不完整");
        }
        proxyApiKeyService.requireOwnedKey(merchantUserId, proxyApiKeyId);
        ProxyApiKeyPoolBinding binding = proxyApiKeyPoolBindingMapper.selectOne(new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                .eq(ProxyApiKeyPoolBinding::getMerchantUserId, merchantUserId)
                .eq(ProxyApiKeyPoolBinding::getProxyApiKeyId, proxyApiKeyId)
                .eq(ProxyApiKeyPoolBinding::getId, bindingId)
                .last("LIMIT 1"));
        if (binding == null) {
            throw new IllegalArgumentException("子池绑定不存在或无权限访问");
        }
        return binding;
    }

    private String normalizeBindingRole(String bindingRole) {
        String normalized = bindingRole.trim().toUpperCase();
        if (!List.of("PRIMARY", "SECONDARY", "HOT_STANDBY").contains(normalized)) {
            throw new IllegalArgumentException("bindingRole 不合法");
        }
        return normalized;
    }

    private String normalizeEditableStatus(String status) {
        String normalized = status.trim().toUpperCase();
        if (!List.of("ACTIVE", "COOLING", "DRAINING").contains(normalized)) {
            throw new IllegalArgumentException("status 不合法");
        }
        return normalized;
    }
}
