package com.monquiet.autogpt.job;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ProxyTokenPreRefreshJob {

    @Scheduled(fixedDelayString = "${app.proxy.pool.token-pre-refresh-interval-ms:300000}")
    public void run() {
        // TODO: reserved for future token pre-refresh scan
    }
}
