package com.monquiet.autogpt.service;

import com.monquiet.autogpt.entity.ProxyRequestLog;
import com.monquiet.autogpt.mapper.ProxyRequestLogMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ProxyRequestLogService {

    @Autowired
    private ProxyRequestLogMapper proxyRequestLogMapper;

    public void save(ProxyRequestLog log) {
        if (log == null) {
            return;
        }
        proxyRequestLogMapper.insert(log);
    }
}
