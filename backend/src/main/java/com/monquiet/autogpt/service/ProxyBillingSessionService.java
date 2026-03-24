package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.entity.ProxyBillingSession;
import com.monquiet.autogpt.mapper.ProxyBillingSessionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class ProxyBillingSessionService {

    @Autowired
    private ProxyBillingSessionMapper proxyBillingSessionMapper;

    public ProxyBillingSession findByTraceId(String traceId) {
        if (!StringUtils.hasText(traceId)) {
            return null;
        }
        LambdaQueryWrapper<ProxyBillingSession> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ProxyBillingSession::getTraceId, traceId);
        return proxyBillingSessionMapper.selectOne(wrapper);
    }

    public ProxyBillingSession findById(Long id) {
        if (id == null) {
            return null;
        }
        return proxyBillingSessionMapper.selectById(id);
    }

    public void save(ProxyBillingSession session) {
        if (session == null) {
            return;
        }
        proxyBillingSessionMapper.insert(session);
    }

    public void update(ProxyBillingSession session) {
        if (session == null || session.getId() == null) {
            return;
        }
        proxyBillingSessionMapper.updateById(session);
    }
}
