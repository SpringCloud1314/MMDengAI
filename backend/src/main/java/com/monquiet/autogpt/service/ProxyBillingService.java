package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.monquiet.autogpt.config.ProxyBillingConfigProperties;
import com.monquiet.autogpt.dto.ProxyGatewayAuthContext;
import com.monquiet.autogpt.dto.ProxyGatewayUsageResult;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.entity.ProxyBillingSession;
import com.monquiet.autogpt.entity.ProxyUsageLedger;
import com.monquiet.autogpt.mapper.ProxyApiKeyMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class ProxyBillingService {

    private static final long MIN_PRECONSUME = 1L;
    private static final String SESSION_STATUS_PRE_CONSUMED = "PRE_CONSUMED";
    private static final String SESSION_STATUS_SETTLED = "SETTLED";
    private static final String SESSION_STATUS_REFUNDED = "REFUNDED";

    @Autowired
    private ProxyApiKeyService proxyApiKeyService;

    @Autowired
    private ProxyApiKeyMapper proxyApiKeyMapper;

    @Autowired
    private ProxyUsageLedgerService proxyUsageLedgerService;

    @Autowired
    private ProxyBillingConfigProperties billingConfigProperties;

    @Autowired
    private ProxyBillingSessionService proxyBillingSessionService;

    @Autowired
    private ProxyRatioConfigService proxyRatioConfigService;

    public long estimatePreConsume(JsonNode payload) {
        return MIN_PRECONSUME;
    }

    public Long calculateActualConsume(ProviderExecutionResult result,
                                       String model,
                                       String providerCode,
                                       Long merchantUserId) {
        if (result == null) {
            return null;
        }
        return calculateActualConsume(result.getPromptTokens(),
                result.getCompletionTokens(),
                result.getTotalTokens(),
                model,
                providerCode,
                merchantUserId);
    }

    public Long calculateActualConsume(Long promptTokens,
                                       Long completionTokens,
                                       Long totalTokens,
                                       String model,
                                       String providerCode,
                                       Long merchantUserId) {
        BillingRatioSnapshot snapshot = resolveRatioSnapshot(merchantUserId, providerCode, model);
        return calculateActualConsume(promptTokens, completionTokens, totalTokens, snapshot);
    }

    public Long calculateActualConsume(Long promptTokens,
                                       Long completionTokens,
                                       Long totalTokens,
                                       BillingRatioSnapshot snapshot) {
        Long total = totalTokens;
        if (total == null) {
            if (promptTokens != null || completionTokens != null) {
                total = (promptTokens != null ? promptTokens : 0L) + (completionTokens != null ? completionTokens : 0L);
            }
        }
        if ((promptTokens == null && completionTokens == null) && (total == null || total <= 0)) {
            return null;
        }
        BillingRatioSnapshot safeSnapshot = snapshot != null ? snapshot : BillingRatioSnapshot.defaultSnapshot();

        long prompt = promptTokens != null ? promptTokens : 0L;
        long completion = completionTokens != null ? completionTokens : 0L;
        long computedTotal = prompt + completion;
        if (computedTotal <= 0 && total != null) {
            computedTotal = total;
        }
        if (computedTotal <= 0) {
            return null;
        }

        if (promptTokens != null || completionTokens != null) {
            long promptAmount = applyRatio(prompt, safeSnapshot.getPromptRatio());
            long completionAmount = applyRatio(completion, safeSnapshot.getCompletionEffectiveRatio());
            long combined = promptAmount + completionAmount;
            return combined > 0 ? combined : null;
        }
        return applyRatio(computedTotal, safeSnapshot.getPromptRatio());
    }

    public BillingRatioSnapshot resolveRatioSnapshot(Long merchantUserId, String providerCode, String model) {
        long baseRatio = billingConfigProperties != null ? billingConfigProperties.getQuotaPerToken() : 1;
        baseRatio = Math.max(baseRatio, 1);
        ProxyRatioConfigService.RatioSnapshot snapshot = proxyRatioConfigService != null
                ? proxyRatioConfigService.resolveRatio(merchantUserId, providerCode, model)
                : null;
        double modelRatio = snapshot != null ? snapshot.getModelRatio() : 1D;
        double completionRatio = snapshot != null ? snapshot.getCompletionRatio() : 1D;
        double groupRatio = snapshot != null ? snapshot.getGroupRatio() : 1D;
        double promptRatio = baseRatio * modelRatio * groupRatio;
        double completionEffectiveRatio = promptRatio * completionRatio;
        return new BillingRatioSnapshot(baseRatio, modelRatio, completionRatio, groupRatio, promptRatio, completionEffectiveRatio);
    }

    private long applyRatio(long tokens, double ratio) {
        if (tokens <= 0) {
            return 0L;
        }
        double raw = tokens * Math.max(ratio, 0.01D);
        return (long) Math.ceil(raw);
    }

    public static final class BillingRatioSnapshot {
        private final long baseRatio;
        private final double modelRatio;
        private final double completionRatio;
        private final double groupRatio;
        private final double promptRatio;
        private final double completionEffectiveRatio;

        private BillingRatioSnapshot(long baseRatio,
                                     double modelRatio,
                                     double completionRatio,
                                     double groupRatio,
                                     double promptRatio,
                                     double completionEffectiveRatio) {
            this.baseRatio = baseRatio;
            this.modelRatio = modelRatio;
            this.completionRatio = completionRatio;
            this.groupRatio = groupRatio;
            this.promptRatio = promptRatio;
            this.completionEffectiveRatio = completionEffectiveRatio;
        }

        public static BillingRatioSnapshot defaultSnapshot() {
            return new BillingRatioSnapshot(1L, 1D, 1D, 1D, 1D, 1D);
        }

        public long getBaseRatio() {
            return baseRatio;
        }

        public double getModelRatio() {
            return modelRatio;
        }

        public double getCompletionRatio() {
            return completionRatio;
        }

        public double getGroupRatio() {
            return groupRatio;
        }

        public double getPromptRatio() {
            return promptRatio;
        }

        public double getCompletionEffectiveRatio() {
            return completionEffectiveRatio;
        }
    }

    @Transactional
    public BillingSession preConsume(ProxyGatewayAuthContext authContext,
                                     long amount,
                                     String requestIp,
                                     String traceId,
                                     String requestPath,
                                     String model) {
        if (authContext == null) {
            throw new IllegalArgumentException("代理 key 不存在");
        }
        long actual = amount > 0 ? amount : MIN_PRECONSUME;
        if (StringUtils.hasText(traceId)) {
            ProxyBillingSession existing = proxyBillingSessionService.findByTraceId(traceId);
            if (existing != null) {
                return buildBillingSession(existing, authContext);
            }
        }

        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(authContext.getMerchantUserId(), authContext.getProxyApiKeyId());
        long remaining = key.getQuotaRemaining() != null ? key.getQuotaRemaining() : 0L;
        if (remaining < actual) {
            throw new IllegalArgumentException("代理 key 额度不足");
        }

        ProxyBillingSession session = null;
        if (StringUtils.hasText(traceId)) {
            session = new ProxyBillingSession();
            session.setTraceId(traceId);
            session.setMerchantUserId(key.getMerchantUserId());
            session.setProxyApiKeyId(key.getId());
            session.setRequestPath(requestPath);
            session.setModel(model);
            session.setPreConsumed(actual);
            session.setStatus(SESSION_STATUS_PRE_CONSUMED);
            try {
                proxyBillingSessionService.save(session);
            } catch (DuplicateKeyException e) {
                ProxyBillingSession stored = proxyBillingSessionService.findByTraceId(traceId);
                if (stored != null) {
                    return buildBillingSession(stored, authContext);
                }
                throw e;
            }
        }

        long used = key.getQuotaUsed() != null ? key.getQuotaUsed() : 0L;
        key.setQuotaRemaining(remaining - actual);
        key.setQuotaUsed(used + actual);
        key.setLastUsedAt(LocalDateTime.now());
        if (StringUtils.hasText(requestIp)) {
            key.setLastUsedIp(requestIp);
        }
        proxyApiKeyMapper.updateById(key);

        ProxyUsageLedger ledger = new ProxyUsageLedger();
        ledger.setMerchantUserId(key.getMerchantUserId());
        ledger.setProxyApiKeyId(key.getId());
        ledger.setChangeAmount(-actual);
        ledger.setBalanceAfter(key.getQuotaRemaining());
        ledger.setUsageType("PRE_CONSUME");
        if (session != null && session.getId() != null) {
            ledger.setReferenceType("BILLING_SESSION");
            ledger.setReferenceId(session.getId());
        } else {
            ledger.setReferenceType("REQUEST");
        }
        ledger.setDescription("proxy pre-consume");
        proxyUsageLedgerService.save(ledger);

        return new BillingSession(session != null ? session.getId() : null,
                traceId,
                key.getId(),
                key.getMerchantUserId(),
                actual,
                key.getQuotaRemaining());
    }

    @Transactional
    public ProxyGatewayUsageResult refund(ProxyGatewayAuthContext authContext,
                                          BillingSession session,
                                          String reason,
                                          String providerCode,
                                          String ratioSnapshot) {
        if (authContext == null || session == null) {
            return ProxyGatewayUsageResult.builder().build();
        }
        ProxyBillingSession persisted = resolveSession(session);
        if (persisted != null) {
            if (SESSION_STATUS_REFUNDED.equals(persisted.getStatus()) || SESSION_STATUS_SETTLED.equals(persisted.getStatus())) {
                return buildUsageResultFromSession(persisted, authContext);
            }
        }
        Long preConsumedValue = session.getPreConsumed();
        if (preConsumedValue == null && persisted != null) {
            preConsumedValue = persisted.getPreConsumed();
        }
        if (preConsumedValue == null || preConsumedValue <= 0) {
            return ProxyGatewayUsageResult.builder().build();
        }

        long amount = preConsumedValue;
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(authContext.getMerchantUserId(), authContext.getProxyApiKeyId());
        long remaining = key.getQuotaRemaining() != null ? key.getQuotaRemaining() : 0L;
        long used = key.getQuotaUsed() != null ? key.getQuotaUsed() : 0L;
        key.setQuotaRemaining(remaining + amount);
        key.setQuotaUsed(Math.max(0, used - amount));
        proxyApiKeyMapper.updateById(key);

        ProxyUsageLedger ledger = new ProxyUsageLedger();
        ledger.setMerchantUserId(key.getMerchantUserId());
        ledger.setProxyApiKeyId(key.getId());
        ledger.setChangeAmount(amount);
        ledger.setBalanceAfter(key.getQuotaRemaining());
        ledger.setUsageType("REFUND");
        if (StringUtils.hasText(providerCode)) {
            ledger.setProviderCode(providerCode);
        }
        Long sessionId = session.getSessionId();
        if (sessionId == null && persisted != null) {
            sessionId = persisted.getId();
        }
        if (sessionId != null) {
            ledger.setReferenceType("BILLING_SESSION");
            ledger.setReferenceId(sessionId);
        } else {
            ledger.setReferenceType("REQUEST");
        }
        ledger.setDescription(StringUtils.hasText(reason) ? reason : "refund");
        proxyUsageLedgerService.save(ledger);

        if (persisted != null) {
            updateSession(persisted, 0L, amount, providerCode, ratioSnapshot, SESSION_STATUS_REFUNDED);
        }

        return ProxyGatewayUsageResult.builder()
                .preConsumed(amount)
                .refunded(amount)
                .balanceAfter(key.getQuotaRemaining())
                .build();
    }

    @Transactional
    public ProxyGatewayUsageResult finalizeSuccess(ProxyGatewayAuthContext authContext,
                                                   BillingSession session,
                                                   Long actualConsumed,
                                                   String providerCode,
                                                   String ratioSnapshot) {
        if (authContext == null || session == null) {
            return ProxyGatewayUsageResult.builder().build();
        }
        ProxyBillingSession persisted = resolveSession(session);
        if (persisted != null) {
            if (SESSION_STATUS_SETTLED.equals(persisted.getStatus()) || SESSION_STATUS_REFUNDED.equals(persisted.getStatus())) {
                return buildUsageResultFromSession(persisted, authContext);
            }
        }
        Long preConsumedValue = session.getPreConsumed();
        if (preConsumedValue == null && persisted != null) {
            preConsumedValue = persisted.getPreConsumed();
        }
        if (preConsumedValue == null) {
            return ProxyGatewayUsageResult.builder().build();
        }
        long preConsumed = preConsumedValue;
        long actual = actualConsumed != null ? actualConsumed : preConsumed;
        if (actual == preConsumed && actual == 0L) {
            long minSuccess = billingConfigProperties != null ? billingConfigProperties.getMinSuccessQuota() : 1;
            actual = Math.max(minSuccess, 1);
        }
        if (actual == preConsumed) {
            ProxyApiKey key = proxyApiKeyService.requireOwnedKey(authContext.getMerchantUserId(), authContext.getProxyApiKeyId());
            Long balanceAfter = session.getBalanceAfter() != null ? session.getBalanceAfter() : key.getQuotaRemaining();
            if (persisted != null) {
                updateSession(persisted, actual, 0L, providerCode, ratioSnapshot, SESSION_STATUS_SETTLED);
            }
            return ProxyGatewayUsageResult.builder()
                    .preConsumed(preConsumed)
                    .actualConsumed(actual)
                    .balanceAfter(balanceAfter)
                    .build();
        }
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(authContext.getMerchantUserId(), authContext.getProxyApiKeyId());
        long remaining = key.getQuotaRemaining() != null ? key.getQuotaRemaining() : 0L;
        long used = key.getQuotaUsed() != null ? key.getQuotaUsed() : 0L;
        long delta = actual - preConsumed;
        Long refundAmount = 0L;
        Long sessionId = session.getSessionId();
        if (sessionId == null && persisted != null) {
            sessionId = persisted.getId();
        }
        if (delta > 0) {
            if (remaining < delta) {
                throw new IllegalArgumentException("额度不足，无法补扣");
            }
            key.setQuotaRemaining(remaining - delta);
            key.setQuotaUsed(used + delta);
            proxyApiKeyMapper.updateById(key);

            ProxyUsageLedger ledger = new ProxyUsageLedger();
            ledger.setMerchantUserId(key.getMerchantUserId());
            ledger.setProxyApiKeyId(key.getId());
            ledger.setChangeAmount(-delta);
            ledger.setBalanceAfter(key.getQuotaRemaining());
            ledger.setUsageType("SETTLE");
            if (StringUtils.hasText(providerCode)) {
                ledger.setProviderCode(providerCode);
            }
            if (sessionId != null) {
                ledger.setReferenceType("BILLING_SESSION");
                ledger.setReferenceId(sessionId);
            } else {
                ledger.setReferenceType("REQUEST");
            }
            ledger.setDescription("settle additional consume");
            proxyUsageLedgerService.save(ledger);
        } else {
            long refund = -delta;
            refundAmount = refund;
            key.setQuotaRemaining(remaining + refund);
            key.setQuotaUsed(Math.max(0, used - refund));
            proxyApiKeyMapper.updateById(key);

            ProxyUsageLedger ledger = new ProxyUsageLedger();
            ledger.setMerchantUserId(key.getMerchantUserId());
            ledger.setProxyApiKeyId(key.getId());
            ledger.setChangeAmount(refund);
            ledger.setBalanceAfter(key.getQuotaRemaining());
            ledger.setUsageType("SETTLE_REFUND");
            if (StringUtils.hasText(providerCode)) {
                ledger.setProviderCode(providerCode);
            }
            if (sessionId != null) {
                ledger.setReferenceType("BILLING_SESSION");
                ledger.setReferenceId(sessionId);
            } else {
                ledger.setReferenceType("REQUEST");
            }
            ledger.setDescription("settle refund");
            proxyUsageLedgerService.save(ledger);
        }

        if (persisted != null) {
            updateSession(persisted, actual, refundAmount, providerCode, ratioSnapshot, SESSION_STATUS_SETTLED);
        }

        return ProxyGatewayUsageResult.builder()
                .preConsumed(preConsumed)
                .actualConsumed(actual)
                .balanceAfter(key.getQuotaRemaining())
                .build();
    }

    private BillingSession buildBillingSession(ProxyBillingSession session, ProxyGatewayAuthContext authContext) {
        if (session == null) {
            return null;
        }
        if (authContext != null) {
            if (!Objects.equals(session.getMerchantUserId(), authContext.getMerchantUserId())
                    || !Objects.equals(session.getProxyApiKeyId(), authContext.getProxyApiKeyId())) {
                throw new IllegalArgumentException("billing session 不匹配");
            }
        }
        ProxyApiKey key = proxyApiKeyService.requireOwnedKey(session.getMerchantUserId(), session.getProxyApiKeyId());
        return new BillingSession(session.getId(),
                session.getTraceId(),
                session.getProxyApiKeyId(),
                session.getMerchantUserId(),
                session.getPreConsumed(),
                key.getQuotaRemaining());
    }

    private ProxyBillingSession resolveSession(BillingSession session) {
        if (session == null) {
            return null;
        }
        if (session.getSessionId() != null) {
            return proxyBillingSessionService.findById(session.getSessionId());
        }
        if (StringUtils.hasText(session.getTraceId())) {
            return proxyBillingSessionService.findByTraceId(session.getTraceId());
        }
        return null;
    }

    private ProxyGatewayUsageResult buildUsageResultFromSession(ProxyBillingSession session,
                                                                ProxyGatewayAuthContext authContext) {
        if (session == null) {
            return ProxyGatewayUsageResult.builder().build();
        }
        Long balanceAfter = null;
        if (authContext != null) {
            ProxyApiKey key = proxyApiKeyService.requireOwnedKey(authContext.getMerchantUserId(), authContext.getProxyApiKeyId());
            balanceAfter = key.getQuotaRemaining();
        }
        return ProxyGatewayUsageResult.builder()
                .preConsumed(session.getPreConsumed())
                .actualConsumed(session.getActualConsumed())
                .refunded(session.getRefundAmount())
                .balanceAfter(balanceAfter)
                .build();
    }

    private void updateSession(ProxyBillingSession session,
                               Long actualConsumed,
                               Long refundAmount,
                               String providerCode,
                               String ratioSnapshot,
                               String status) {
        if (session == null) {
            return;
        }
        if (actualConsumed != null) {
            session.setActualConsumed(actualConsumed);
        }
        if (refundAmount != null) {
            session.setRefundAmount(refundAmount);
        }
        if (StringUtils.hasText(providerCode)) {
            session.setProviderCode(providerCode);
        }
        if (StringUtils.hasText(ratioSnapshot)) {
            session.setRatioSnapshot(ratioSnapshot);
        }
        if (StringUtils.hasText(status)) {
            session.setStatus(status);
        }
        proxyBillingSessionService.update(session);
    }

    public static class BillingSession {
        private final Long sessionId;
        private final String traceId;
        private final Long proxyApiKeyId;
        private final Long merchantUserId;
        private final Long preConsumed;
        private final Long balanceAfter;

        public BillingSession(Long sessionId,
                              String traceId,
                              Long proxyApiKeyId,
                              Long merchantUserId,
                              Long preConsumed,
                              Long balanceAfter) {
            this.sessionId = sessionId;
            this.traceId = traceId;
            this.proxyApiKeyId = proxyApiKeyId;
            this.merchantUserId = merchantUserId;
            this.preConsumed = preConsumed;
            this.balanceAfter = balanceAfter;
        }

        public Long getSessionId() {
            return sessionId;
        }

        public String getTraceId() {
            return traceId;
        }

        public Long getProxyApiKeyId() {
            return proxyApiKeyId;
        }

        public Long getMerchantUserId() {
            return merchantUserId;
        }

        public Long getPreConsumed() {
            return preConsumed;
        }

        public Long getBalanceAfter() {
            return balanceAfter;
        }
    }
}
