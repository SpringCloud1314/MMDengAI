package com.monquiet.autogpt.service;

import com.monquiet.autogpt.config.ProxyCacheConfigProperties;
import com.monquiet.autogpt.entity.ProxyApiKey;
import com.monquiet.autogpt.entity.ProxyApiKeyPoolBinding;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Service
public class ProxyLocalCacheService {

    private final ConcurrentHashMap<String, CacheEntry<ProxyApiKey>> keyCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CacheEntry<List<ProxyApiKeyPoolBinding>>> bindingCache = new ConcurrentHashMap<>();

    @Autowired
    private ProxyCacheConfigProperties cacheConfigProperties;

    public ProxyApiKey resolveActiveKey(String rawKey, Supplier<ProxyApiKey> loader) {
        if (!StringUtils.hasText(rawKey) || loader == null) {
            return null;
        }
        long ttlMs = Math.max(cacheConfigProperties.getKeyTtlMs(), 0);
        if (ttlMs == 0) {
            return loader.get();
        }
        CacheEntry<ProxyApiKey> cached = keyCache.get(rawKey);
        if (cached != null && !cached.isExpired()) {
            return cached.getValue();
        }
        ProxyApiKey loaded = loader.get();
        if (loaded != null) {
            keyCache.put(rawKey, CacheEntry.of(loaded, ttlMs));
        } else {
            keyCache.remove(rawKey);
        }
        return loaded;
    }

    public List<ProxyApiKeyPoolBinding> listActiveBindings(Long merchantUserId,
                                                           Long proxyApiKeyId,
                                                           Supplier<List<ProxyApiKeyPoolBinding>> loader) {
        if (merchantUserId == null || proxyApiKeyId == null || loader == null) {
            return Collections.emptyList();
        }
        long ttlMs = Math.max(cacheConfigProperties.getBindingTtlMs(), 0);
        if (ttlMs == 0) {
            List<ProxyApiKeyPoolBinding> loaded = loader.get();
            return loaded != null ? loaded : Collections.emptyList();
        }
        String key = buildBindingKey(merchantUserId, proxyApiKeyId);
        CacheEntry<List<ProxyApiKeyPoolBinding>> cached = bindingCache.get(key);
        if (cached != null && !cached.isExpired()) {
            return cached.getValue();
        }
        List<ProxyApiKeyPoolBinding> loaded = loader.get();
        List<ProxyApiKeyPoolBinding> safe = loaded != null ? loaded : Collections.emptyList();
        bindingCache.put(key, CacheEntry.of(safe, ttlMs));
        return safe;
    }

    public void invalidateBindings(Long merchantUserId, Long proxyApiKeyId) {
        if (merchantUserId == null || proxyApiKeyId == null) {
            return;
        }
        bindingCache.remove(buildBindingKey(merchantUserId, proxyApiKeyId));
    }

    private String buildBindingKey(Long merchantUserId, Long proxyApiKeyId) {
        return merchantUserId + ":" + proxyApiKeyId;
    }

    private static final class CacheEntry<T> {
        private final T value;
        private final long expiresAt;

        private CacheEntry(T value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }

        static <T> CacheEntry<T> of(T value, long ttlMs) {
            long expiry = System.currentTimeMillis() + Math.max(ttlMs, 0);
            return new CacheEntry<>(value, expiry);
        }

        T getValue() {
            return value;
        }

        boolean isExpired() {
            return System.currentTimeMillis() >= expiresAt;
        }

        @Override
        public int hashCode() {
            return Objects.hash(value, expiresAt);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null || getClass() != obj.getClass()) {
                return false;
            }
            CacheEntry<?> other = (CacheEntry<?>) obj;
            return expiresAt == other.expiresAt && Objects.equals(value, other.value);
        }
    }
}
