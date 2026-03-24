package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import com.monquiet.autogpt.mapper.ProxyApiKeyPoolBindingMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Service
public class ProxyCredentialSelectorService {

    @Autowired
    private ProxyApiKeyPoolBindingMapper proxyApiKeyPoolBindingMapper;

    @Autowired
    private ProxyLocalCacheService proxyLocalCacheService;

    public List<ProxyApiKeyPoolBinding> selectCandidates(ProxyGatewayAuthContext authContext, String model) {
        if (authContext == null || authContext.getMerchantUserId() == null || authContext.getProxyApiKeyId() == null) {
            return Collections.emptyList();
        }

        List<ProxyApiKeyPoolBinding> bindings = proxyLocalCacheService.listActiveBindings(
                authContext.getMerchantUserId(),
                authContext.getProxyApiKeyId(),
                () -> proxyApiKeyPoolBindingMapper.selectList(
                        new LambdaQueryWrapper<ProxyApiKeyPoolBinding>()
                                .eq(ProxyApiKeyPoolBinding::getMerchantUserId, authContext.getMerchantUserId())
                                .eq(ProxyApiKeyPoolBinding::getProxyApiKeyId, authContext.getProxyApiKeyId())
                                .eq(ProxyApiKeyPoolBinding::getStatus, "ACTIVE")
                                .orderByDesc(ProxyApiKeyPoolBinding::getPriority)
                                .orderByAsc(ProxyApiKeyPoolBinding::getId)
                )
        );
        if (bindings.isEmpty()) {
            return bindings;
        }

        String strategy = authContext.getStickyStrategy();
        if (StringUtils.hasText(strategy) && "KEY_MODEL".equalsIgnoreCase(strategy) && StringUtils.hasText(model)) {
            return reorderBySticky(bindings, authContext.getProxyApiKeyId(), model);
        }
        return bindings;
    }

    public void markSuccess(ProxyApiKeyPoolBinding binding) {
        if (binding == null || binding.getId() == null) {
            return;
        }
        binding.setLastSuccessAt(LocalDateTime.now());
        binding.setFailureCountWindow(0);
        proxyApiKeyPoolBindingMapper.updateById(binding);
    }

    public void markFailure(ProxyApiKeyPoolBinding binding) {
        if (binding == null || binding.getId() == null) {
            return;
        }
        int current = binding.getFailureCountWindow() != null ? binding.getFailureCountWindow() : 0;
        binding.setFailureCountWindow(current + 1);
        binding.setLastFailureAt(LocalDateTime.now());
        proxyApiKeyPoolBindingMapper.updateById(binding);
    }

    private List<ProxyApiKeyPoolBinding> reorderBySticky(List<ProxyApiKeyPoolBinding> bindings,
                                                         Long proxyApiKeyId,
                                                         String model) {
        if (bindings == null || bindings.size() <= 1) {
            return bindings;
        }
        int index = Math.abs(Objects.hash(proxyApiKeyId, model)) % bindings.size();
        List<ProxyApiKeyPoolBinding> reordered = new ArrayList<>(bindings.size());
        ProxyApiKeyPoolBinding sticky = bindings.get(index);
        reordered.add(sticky);
        for (int i = 0; i < bindings.size(); i++) {
            if (i == index) {
                continue;
            }
            reordered.add(bindings.get(i));
        }
        return reordered;
    }
}
