package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.entity.ActivationKey;
import com.monquiet.autogpt.entity.ActivationKeyUsageLog;
import com.monquiet.autogpt.entity.KeyErrorLog;
import com.monquiet.autogpt.mapper.ActivationKeyMapper;
import com.monquiet.autogpt.mapper.ActivationKeyUsageLogMapper;
import com.monquiet.autogpt.mapper.KeyErrorLogMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class KeyValidationService {

    @Autowired
    private KeyErrorLogMapper keyErrorLogMapper;
    
    @Autowired
    private ActivationKeyMapper activationKeyMapper;

    @Autowired
    private ActivationKeyUsageLogMapper activationKeyUsageLogMapper;

    /**
     * 获取当前被锁定的情况防抖状态
     */
    public KeyErrorLog getErrorStatus(Long userId) {
        LambdaQueryWrapper<KeyErrorLog> query = new LambdaQueryWrapper<>();
        query.eq(KeyErrorLog::getUserId, userId);
        KeyErrorLog log = keyErrorLogMapper.selectOne(query);
        if (log == null) {
            log = new KeyErrorLog();
            log.setUserId(userId);
            log.setErrorCount(0);
            try {
                keyErrorLogMapper.insert(log);
            } catch (DuplicateKeyException e) {
                log = keyErrorLogMapper.selectOne(query);
                if (log == null) {
                    throw e;
                }
            }
        }
        return log;
    }

    /**
     * 验证Key并处理输错锁定逻辑
     */
    public ActivationKey validateAndLock(Long userId, String keyValue) {
        KeyErrorLog errorLog = getErrorStatus(userId);
        
        // 1. 检查是否在锁定状态
        if (errorLog.getLockedUntil() != null && errorLog.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new RuntimeException("验证过度频繁，为保护系统，您的验证功能已被锁定。请在 " + errorLog.getLockedUntil().toString().substring(11, 16) + " 之后再试。");
        }
        
        // 2. 查询 Key 是否真实有效（存在、且状态必须是：1可用、并且没过期）
        LambdaQueryWrapper<ActivationKey> keyQuery = new LambdaQueryWrapper<>();
        keyQuery.eq(ActivationKey::getKeyValue, keyValue);
        ActivationKey key = activationKeyMapper.selectOne(keyQuery);
        
        boolean isKeyInvalid = key == null 
                               || key.getStatus() != 1 
                               || (key.getExpiresAt() != null && key.getExpiresAt().isBefore(LocalDateTime.now()));

        if (isKeyInvalid) {
            // 验证失败：增加错误次数
            errorLog.setErrorCount(errorLog.getErrorCount() + 1);
            errorLog.setLastAttemptAt(LocalDateTime.now());
            
            // 连续错 5 次直接锁定 30 分钟
            if (errorLog.getErrorCount() >= 5) {
                errorLog.setLockedUntil(LocalDateTime.now().plusMinutes(30));
                keyErrorLogMapper.updateById(errorLog);
                throw new RuntimeException("连续 5 次输入错误 Key，您的验证已锁定 30 分钟。");
            }
            
            keyErrorLogMapper.updateById(errorLog);
            throw new RuntimeException("Key 不存在、已失效或已被他人使用。当前已错 " + errorLog.getErrorCount() + " 次 (超 5 次将被锁定)");
        }
        
        // 3. 验证通过：清零错误次数和锁定状态
        if (errorLog.getErrorCount() > 0 || errorLog.getLockedUntil() != null) {
            errorLog.setErrorCount(0);
            errorLog.setLockedUntil(null);
            keyErrorLogMapper.updateById(errorLog);
        }
        
        return key; // 返回通过的 key 供后续使用
    }

    /**
     * 校验并消费 Key（标记已使用）
     */
    @Transactional(rollbackFor = Exception.class)
    public ActivationKey validateAndConsume(Long userId, String keyValue) {
        ActivationKey key = validateAndLock(userId, keyValue);

        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<ActivationKey> update = new LambdaUpdateWrapper<>();
        update.eq(ActivationKey::getId, key.getId())
                .eq(ActivationKey::getStatus, 1)
                .set(ActivationKey::getStatus, 0)
                .set(ActivationKey::getUsedBy, userId)
                .set(ActivationKey::getUsedAt, now);

        int updated = activationKeyMapper.update(null, update);
        if (updated == 0) {
            throw new RuntimeException("Key 已被使用或已失效");
        }

        ActivationKeyUsageLog usageLog = new ActivationKeyUsageLog();
        usageLog.setKeyId(key.getId());
        usageLog.setKeyValue(key.getKeyValue());
        usageLog.setUsedBy(userId);
        usageLog.setUsedAt(now);
        activationKeyUsageLogMapper.insert(usageLog);

        key.setStatus(0);
        key.setUsedBy(userId);
        key.setUsedAt(now);
        return key;
    }
}
