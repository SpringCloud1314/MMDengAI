package com.monquiet.autogpt.job;

import com.monquiet.autogpt.service.UpstreamAccountRuntimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class ProxyCoolingRecoveryJob {

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    @Scheduled(fixedDelayString = "${app.proxy.pool.cooling-recovery-interval-ms:60000}")
    public void run() {
        upstreamAccountRuntimeService.recoverCoolingAccounts(LocalDateTime.now());
    }
}
