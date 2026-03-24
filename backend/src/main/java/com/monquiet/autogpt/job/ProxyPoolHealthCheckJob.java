package com.monquiet.autogpt.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.mapper.ProxyApiKeyMapper;
import com.monquiet.autogpt.service.ProxyPoolRebuildService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ProxyPoolHealthCheckJob {

    @Autowired
    private ProxyApiKeyMapper proxyApiKeyMapper;

    @Autowired
    private ProxyPoolRebuildService proxyPoolRebuildService;

    @Scheduled(fixedDelayString = "${app.proxy.pool.health-check-interval-ms:60000}")
    public void run() {
        List<ProxyApiKey> keys = proxyApiKeyMapper.selectList(
                new LambdaQueryWrapper<ProxyApiKey>()
                        .in(ProxyApiKey::getPoolStatus, List.of("DEGRADED", "EXHAUSTED"))
                        .orderByDesc(ProxyApiKey::getUpdatedAt)
                        .last("LIMIT 100")
        );
        if (keys == null || keys.isEmpty()) {
            return;
        }
        for (ProxyApiKey key : keys) {
            if (key == null || key.getMerchantUserId() == null || key.getId() == null) {
                continue;
            }
            proxyPoolRebuildService.autoRebuildIfPossible(
                    key.getMerchantUserId(),
                    key.getId(),
                    3,
                    "health_check"
            );
        }
    }
}
