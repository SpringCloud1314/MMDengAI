package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.config.DefaultMailPoolCacheProperties;
import com.monquiet.autogpt.dto.AdminDefaultMailPoolConfigDTO;
import com.monquiet.autogpt.dto.AdminDefaultMailPoolConfigSaveRequest;
import com.monquiet.autogpt.entity.DefaultMailPoolConfig;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.mapper.DefaultMailPoolConfigMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultMailPoolConfigService {

    private final DefaultMailPoolConfigMapper defaultMailPoolConfigMapper;
    private final DefaultMailPoolCacheProperties cacheProperties;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate stringRedisTemplate;

    public UserConfig pickDefaultUserConfig() {
        List<CachedDefaultMailPoolItem> enabledPool = loadEnabledPool();
        if (enabledPool.isEmpty()) {
            return null;
        }

        List<ResolvedDefaultMailPoolItem> validPool = new ArrayList<>();
        for (CachedDefaultMailPoolItem item : enabledPool) {
            String mailDomain = trimToNull(item.mailDomain);
            String cfMailApiBase = trimToNull(item.cfMailApiBase);
            String adminPassword = trimToNull(safeDecrypt(item.adminPasswordEnc));
            String jwtToken = trimToNull(safeDecrypt(item.jwtTokenEnc));
            if (!StringUtils.hasText(mailDomain)
                    || !StringUtils.hasText(cfMailApiBase)
                    || !StringUtils.hasText(adminPassword)
                    || !StringUtils.hasText(jwtToken)) {
                log.warn("默认配置池跳过无效项: id={}, name={}", item.id, item.name);
                continue;
            }
            ResolvedDefaultMailPoolItem resolved = new ResolvedDefaultMailPoolItem();
            resolved.id = item.id;
            resolved.name = item.name;
            resolved.mailDomain = mailDomain;
            resolved.cfMailApiBase = cfMailApiBase;
            resolved.adminPassword = adminPassword;
            resolved.jwtToken = jwtToken;
            resolved.weight = item.weight;
            validPool.add(resolved);
        }
        if (validPool.isEmpty()) {
            return null;
        }

        ResolvedDefaultMailPoolItem selected = chooseResolvedByWeight(validPool);
        if (selected == null) {
            return null;
        }

        UserConfig config = new UserConfig();
        config.setHasCustomConfig(0);
        config.setMailDomain(selected.mailDomain);
        config.setCfMailApiBase(selected.cfMailApiBase);
        config.setAdminPasswordsEnc(selected.adminPassword + "||" + selected.jwtToken);
        log.info("默认配置池命中: id={}, name={}, domain={}", selected.id, selected.name, selected.mailDomain);
        return config;
    }

    public List<AdminDefaultMailPoolConfigDTO> listAll() {
        LambdaQueryWrapper<DefaultMailPoolConfig> query = new LambdaQueryWrapper<>();
        query.orderByAsc(DefaultMailPoolConfig::getSortOrder)
                .orderByAsc(DefaultMailPoolConfig::getId);
        List<DefaultMailPoolConfig> list = defaultMailPoolConfigMapper.selectList(query);
        List<AdminDefaultMailPoolConfigDTO> result = new ArrayList<>();
        for (DefaultMailPoolConfig item : list) {
            result.add(toAdminDto(item));
        }
        return result;
    }

    public AdminDefaultMailPoolConfigDTO create(Long operatorId, AdminDefaultMailPoolConfigSaveRequest request) {
        DefaultMailPoolConfig entity = new DefaultMailPoolConfig();
        fillByRequest(entity, request);
        entity.setCreatedBy(operatorId);
        entity.setUpdatedBy(operatorId);
        defaultMailPoolConfigMapper.insert(entity);
        evictCache();
        return toAdminDto(defaultMailPoolConfigMapper.selectById(entity.getId()));
    }

    public AdminDefaultMailPoolConfigDTO update(Long id, Long operatorId, AdminDefaultMailPoolConfigSaveRequest request) {
        DefaultMailPoolConfig existing = defaultMailPoolConfigMapper.selectById(id);
        if (existing == null) {
            throw new IllegalArgumentException("默认配置不存在");
        }
        fillByRequest(existing, request);
        existing.setUpdatedBy(operatorId);
        defaultMailPoolConfigMapper.updateById(existing);
        evictCache();
        return toAdminDto(defaultMailPoolConfigMapper.selectById(id));
    }

    public void updateStatus(Long id, Long operatorId, boolean enabled) {
        DefaultMailPoolConfig existing = defaultMailPoolConfigMapper.selectById(id);
        if (existing == null) {
            throw new IllegalArgumentException("默认配置不存在");
        }
        existing.setStatus(enabled ? 1 : 0);
        existing.setUpdatedBy(operatorId);
        defaultMailPoolConfigMapper.updateById(existing);
        evictCache();
    }

    public void delete(Long id) {
        DefaultMailPoolConfig existing = defaultMailPoolConfigMapper.selectById(id);
        if (existing == null) {
            throw new IllegalArgumentException("默认配置不存在");
        }
        defaultMailPoolConfigMapper.deleteById(id);
        evictCache();
    }

    private void fillByRequest(DefaultMailPoolConfig entity, AdminDefaultMailPoolConfigSaveRequest request) {
        entity.setName(trimToNull(request.getName()));
        entity.setMailDomain(trimToNull(request.getMailDomain()));
        entity.setCfMailApiBase(trimToNull(request.getCfMailApiBase()));
        entity.setAdminPasswordEnc(EncryptionUtil.encrypt(trimToNull(request.getAdminPassword())));
        entity.setJwtTokenEnc(EncryptionUtil.encrypt(trimToNull(request.getJwtToken())));
        entity.setWeight(request.getWeight() == null || request.getWeight() < 1 ? 1 : request.getWeight());
        entity.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        entity.setStatus(Boolean.FALSE.equals(request.getEnabled()) ? 0 : 1);
        entity.setRemark(trimToNull(request.getRemark()));
    }

    private AdminDefaultMailPoolConfigDTO toAdminDto(DefaultMailPoolConfig entity) {
        AdminDefaultMailPoolConfigDTO dto = new AdminDefaultMailPoolConfigDTO();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setMailDomain(entity.getMailDomain());
        dto.setCfMailApiBase(entity.getCfMailApiBase());
        dto.setAdminPassword(StringUtils.hasText(entity.getAdminPasswordEnc()) ? "********" : "");
        dto.setJwtToken(StringUtils.hasText(entity.getJwtTokenEnc()) ? "******" : "");
        dto.setWeight(entity.getWeight());
        dto.setSortOrder(entity.getSortOrder());
        dto.setEnabled(Integer.valueOf(1).equals(entity.getStatus()));
        dto.setRemark(entity.getRemark());
        dto.setCreatedBy(entity.getCreatedBy());
        dto.setUpdatedBy(entity.getUpdatedBy());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }

    private List<CachedDefaultMailPoolItem> loadEnabledPool() {
        List<CachedDefaultMailPoolItem> cached = loadFromRedis();
        if (cached != null) {
            return cached;
        }
        List<CachedDefaultMailPoolItem> dbItems = loadFromDb();
        saveToRedis(dbItems);
        return dbItems;
    }

    private List<CachedDefaultMailPoolItem> loadFromDb() {
        LambdaQueryWrapper<DefaultMailPoolConfig> query = new LambdaQueryWrapper<>();
        query.eq(DefaultMailPoolConfig::getStatus, 1)
                .orderByAsc(DefaultMailPoolConfig::getSortOrder)
                .orderByAsc(DefaultMailPoolConfig::getId);
        List<DefaultMailPoolConfig> rows = defaultMailPoolConfigMapper.selectList(query);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }

        List<CachedDefaultMailPoolItem> items = new ArrayList<>();
        for (DefaultMailPoolConfig row : rows) {
            if (!StringUtils.hasText(trimToNull(row.getMailDomain()))
                    || !StringUtils.hasText(trimToNull(row.getCfMailApiBase()))
                    || !StringUtils.hasText(trimToNull(row.getAdminPasswordEnc()))
                    || !StringUtils.hasText(trimToNull(row.getJwtTokenEnc()))) {
                continue;
            }
            CachedDefaultMailPoolItem item = new CachedDefaultMailPoolItem();
            item.id = row.getId();
            item.name = row.getName();
            item.mailDomain = row.getMailDomain();
            item.cfMailApiBase = row.getCfMailApiBase();
            item.adminPasswordEnc = row.getAdminPasswordEnc();
            item.jwtTokenEnc = row.getJwtTokenEnc();
            item.weight = row.getWeight() == null || row.getWeight() < 1 ? 1 : row.getWeight();
            item.sortOrder = row.getSortOrder() == null ? 0 : row.getSortOrder();
            items.add(item);
        }

        items.sort(Comparator
                .comparingInt((CachedDefaultMailPoolItem v) -> v.sortOrder)
                .thenComparingLong(v -> v.id == null ? Long.MAX_VALUE : v.id));
        return items;
    }

    private List<CachedDefaultMailPoolItem> loadFromRedis() {
        if (!cacheProperties.isEnabled()) {
            return null;
        }
        try {
            String payload = stringRedisTemplate.opsForValue().get(cacheProperties.getRedisKey());
            if (!StringUtils.hasText(payload)) {
                return null;
            }
            List<CachedDefaultMailPoolItem> list = objectMapper.readValue(
                    payload, new TypeReference<List<CachedDefaultMailPoolItem>>() {
                    });
            return list == null ? Collections.emptyList() : list;
        } catch (DataAccessException ex) {
            log.warn("读取默认配置池 Redis 缓存失败，降级走数据库: {}", ex.getMessage());
            return null;
        } catch (Exception ex) {
            log.warn("解析默认配置池 Redis 缓存失败，降级走数据库: {}", ex.getMessage());
            return null;
        }
    }

    private void saveToRedis(List<CachedDefaultMailPoolItem> dbItems) {
        if (!cacheProperties.isEnabled()) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(dbItems == null ? Collections.emptyList() : dbItems);
            stringRedisTemplate.opsForValue().set(
                    cacheProperties.getRedisKey(),
                    payload,
                    Duration.ofSeconds(Math.max(1, cacheProperties.getTtlSeconds()))
            );
        } catch (DataAccessException ex) {
            log.warn("写入默认配置池 Redis 缓存失败: {}", ex.getMessage());
        } catch (Exception ex) {
            log.warn("序列化默认配置池缓存失败: {}", ex.getMessage());
        }
    }

    private void evictCache() {
        if (!cacheProperties.isEnabled()) {
            return;
        }
        try {
            stringRedisTemplate.delete(cacheProperties.getRedisKey());
        } catch (DataAccessException ex) {
            log.warn("清理默认配置池 Redis 缓存失败: {}", ex.getMessage());
        }
    }

    private CachedDefaultMailPoolItem chooseByWeight(List<CachedDefaultMailPoolItem> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        long totalWeight = 0L;
        for (CachedDefaultMailPoolItem item : items) {
            totalWeight += Math.max(1, item.weight);
        }
        if (totalWeight <= 0L) {
            return items.get(ThreadLocalRandom.current().nextInt(items.size()));
        }

        long cursor = ThreadLocalRandom.current().nextLong(totalWeight) + 1;
        long accumulated = 0L;
        for (CachedDefaultMailPoolItem item : items) {
            accumulated += Math.max(1, item.weight);
            if (cursor <= accumulated) {
                return item;
            }
        }
        return items.get(items.size() - 1);
    }

    private ResolvedDefaultMailPoolItem chooseResolvedByWeight(List<ResolvedDefaultMailPoolItem> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        long totalWeight = 0L;
        for (ResolvedDefaultMailPoolItem item : items) {
            totalWeight += Math.max(1, item.weight);
        }
        if (totalWeight <= 0L) {
            return items.get(ThreadLocalRandom.current().nextInt(items.size()));
        }
        long cursor = ThreadLocalRandom.current().nextLong(totalWeight) + 1;
        long accumulated = 0L;
        for (ResolvedDefaultMailPoolItem item : items) {
            accumulated += Math.max(1, item.weight);
            if (cursor <= accumulated) {
                return item;
            }
        }
        return items.get(items.size() - 1);
    }

    private String safeDecrypt(String value) {
        String trimmed = trimToNull(value);
        if (!StringUtils.hasText(trimmed)) {
            return null;
        }
        try {
            return EncryptionUtil.decrypt(trimmed);
        } catch (Exception ex) {
            return trimmed;
        }
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    @Data
    private static class CachedDefaultMailPoolItem {
        private Long id;
        private String name;
        private String mailDomain;
        private String cfMailApiBase;
        private String adminPasswordEnc;
        private String jwtTokenEnc;
        private Integer weight;
        private Integer sortOrder;
    }

    private static class ResolvedDefaultMailPoolItem {
        private Long id;
        private String name;
        private String mailDomain;
        private String cfMailApiBase;
        private String adminPassword;
        private String jwtToken;
        private Integer weight;
    }
}
