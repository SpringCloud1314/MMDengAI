package com.monquiet.autogpt.service;

import com.monquiet.autogpt.entity.ProxyUsageLedger;
import com.monquiet.autogpt.mapper.ProxyUsageLedgerMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ProxyUsageLedgerService {

    @Autowired
    private ProxyUsageLedgerMapper proxyUsageLedgerMapper;

    public void save(ProxyUsageLedger ledger) {
        if (ledger == null) {
            return;
        }
        proxyUsageLedgerMapper.insert(ledger);
    }
}
