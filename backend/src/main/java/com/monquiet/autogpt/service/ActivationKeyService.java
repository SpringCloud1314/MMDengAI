package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.monquiet.autogpt.dto.ActivationKeyDTO;
import com.monquiet.autogpt.dto.KeyGenerateRequest;
import com.monquiet.autogpt.dto.KeyStatsDTO;
import com.monquiet.autogpt.entity.ActivationKey;
import com.monquiet.autogpt.mapper.ActivationKeyMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ActivationKeyService extends ServiceImpl<ActivationKeyMapper, ActivationKey> {

    private static final String KEY_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int KEY_LENGTH = 24;
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 生成随机 Key 值 (格式: XXXX-XXXX-XXXX-XXXX-XXXX-XXXX)
     */
    private String generateKeyValue() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < KEY_LENGTH; i++) {
            if (i > 0 && i % 4 == 0) {
                sb.append('-');
            }
            sb.append(KEY_CHARS.charAt(RANDOM.nextInt(KEY_CHARS.length())));
        }
        return sb.toString();
    }

    /**
     * 批量生成 Key
     */
    @Transactional(rollbackFor = Exception.class)
    public List<ActivationKeyDTO> generateKeys(KeyGenerateRequest request, Long adminId) {
        int count = request.getCount();
        List<ActivationKey> keys = new ArrayList<>(count);
        Integer expireDays = request.getExpireDays();
        if (expireDays == null || expireDays <= 0) {
            expireDays = 1;
        }

        for (int i = 0; i < count; i++) {
            // 确保 key 唯一
            String keyValue;
            do {
                keyValue = generateKeyValue();
            } while (this.lambdaQuery().eq(ActivationKey::getKeyValue, keyValue).exists());

            ActivationKey key = ActivationKey.builder()
                    .keyValue(keyValue)
                    .createdBy(adminId)
                    .assignedTo(request.getAssignedTo())
                    .status(1) // 可用
                    .createdAt(LocalDateTime.now())
                    .build();

            // 设置过期时间，默认 1 天
            key.setExpiresAt(LocalDateTime.now().plusDays(expireDays));

            keys.add(key);
        }

        this.saveBatch(keys);
        log.info("管理员 [{}] 批量生成了 {} 个 Key", adminId, count);

        return keys.stream().map(this::toDTO).collect(Collectors.toList());
    }

    /**
     * 分页查询所有 Key
     */
    public IPage<ActivationKeyDTO> listKeys(int pageNum, int pageSize, Integer status) {
        Page<ActivationKey> page = new Page<>(pageNum, pageSize);

        LambdaQueryWrapper<ActivationKey> wrapper = new LambdaQueryWrapper<>();
        if (status != null) {
            wrapper.eq(ActivationKey::getStatus, status);
        }
        wrapper.orderByDesc(ActivationKey::getCreatedAt);

        IPage<ActivationKey> result = this.page(page, wrapper);
        return result.convert(this::toDTO);
    }

    /**
     * 废弃一个 Key
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean revokeKey(Long keyId) {
        LambdaUpdateWrapper<ActivationKey> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(ActivationKey::getId, keyId)
                .eq(ActivationKey::getStatus, 1) // 只有可用的才能废弃
                .set(ActivationKey::getStatus, 2);
        return this.update(wrapper);
    }

    /**
     * 获取 Key 统计信息
     */
    public KeyStatsDTO getStats() {
        long total = this.count();
        long available = this.lambdaQuery().eq(ActivationKey::getStatus, 1).count();
        long used = this.lambdaQuery().eq(ActivationKey::getStatus, 0).count();
        long revoked = this.lambdaQuery().eq(ActivationKey::getStatus, 2).count();

        return KeyStatsDTO.builder()
                .total(total)
                .available(available)
                .used(used)
                .revoked(revoked)
                .build();
    }

    /**
     * Entity -> DTO
     */
    private ActivationKeyDTO toDTO(ActivationKey entity) {
        String statusText;
        switch (entity.getStatus()) {
            case 0:
                statusText = "已使用";
                break;
            case 1:
                statusText = "可用";
                break;
            case 2:
                statusText = "已废弃";
                break;
            default:
                statusText = "未知";
        }

        return ActivationKeyDTO.builder()
                .id(entity.getId())
                .keyValue(entity.getKeyValue())
                .assignedTo(entity.getAssignedTo())
                .status(entity.getStatus())
                .statusText(statusText)
                .usedBy(entity.getUsedBy())
                .usedAt(entity.getUsedAt())
                .expiresAt(entity.getExpiresAt())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
