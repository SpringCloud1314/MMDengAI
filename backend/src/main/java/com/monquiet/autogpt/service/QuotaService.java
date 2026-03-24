package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.entity.UserConfig;
import com.monquiet.autogpt.entity.UserQuota;
import com.monquiet.autogpt.mapper.UserConfigMapper;
import com.monquiet.autogpt.mapper.UserQuotaMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

@Service
public class QuotaService {

    @Autowired
    private UserQuotaMapper userQuotaMapper;

    @Autowired
    private UserConfigMapper userConfigMapper;

    @Autowired
    private AuthService authService;

    /**
     * 获取用户当日配额，如果没有则自动初始化
     */
    public UserQuota getTodayQuota(Long userId) {
        if (isAdmin(userId)) {
            return ensureAdminQuota(userId);
        }
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<UserQuota> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(UserQuota::getUserId, userId)
                    .eq(UserQuota::getQuotaDate, today);
        
        UserQuota quota = userQuotaMapper.selectOne(queryWrapper);
        
        if (quota == null) {
            // 初始化今日配额
            quota = buildBaseQuota(userId, today);
            try {
                userQuotaMapper.insert(quota);
                return quota;
            } catch (DuplicateKeyException e) {
                quota = userQuotaMapper.selectOne(queryWrapper);
                if (quota == null) {
                    throw e;
                }
            }
        }

        // 额外校验：如果中途用户修改了配置，这里能动态将最大次数增减，但不超上限
        LambdaQueryWrapper<UserConfig> configWrapper = new LambdaQueryWrapper<>();
        configWrapper.eq(UserConfig::getUserId, userId);
        UserConfig config = userConfigMapper.selectOne(configWrapper);
        
        int baseMaxCount = (config != null && config.getHasCustomConfig() != null && config.getHasCustomConfig() == 1) ? 3 : 1;
        int bonusCount = quota.getBonusCount() != null ? quota.getBonusCount() : 0;
        int currentMaxCount = baseMaxCount + bonusCount;
        
        if (quota.getMaxCount() != currentMaxCount) {
             int diff = currentMaxCount - quota.getMaxCount();
             quota.setMaxCount(currentMaxCount);
             // 剩余配额 = 旧剩余配额 + 新旧上限的差值，不能小于0
             quota.setRemainingCount(Math.max(0, quota.getRemainingCount() + diff));
             userQuotaMapper.updateById(quota);
        }
        
        return quota;
    }

    private UserQuota buildBaseQuota(Long userId, LocalDate today) {
        UserQuota quota = new UserQuota();
        quota.setUserId(userId);
        quota.setQuotaDate(today);
        quota.setUsedCount(0);
        quota.setBonusCount(0);
        
        LambdaQueryWrapper<UserConfig> configWrapper = new LambdaQueryWrapper<>();
        configWrapper.eq(UserConfig::getUserId, userId);
        UserConfig config = userConfigMapper.selectOne(configWrapper);
        int baseMaxCount = (config != null && config.getHasCustomConfig() != null && config.getHasCustomConfig() == 1) ? 3 : 1;
        quota.setMaxCount(baseMaxCount);
        quota.setRemainingCount(baseMaxCount);
        return quota;
    }

    /**
     * 每日签到奖励配额
     */
    public UserQuota grantDailyBonus(Long userId, int bonus) {
        if (isAdmin(userId)) {
            return getTodayQuota(userId);
        }
        if (bonus <= 0) {
            return getTodayQuota(userId);
        }
        UserQuota quota = getTodayQuota(userId);
        int currentBonus = quota.getBonusCount() != null ? quota.getBonusCount() : 0;
        quota.setBonusCount(currentBonus + bonus);
        quota.setMaxCount(quota.getMaxCount() + bonus);
        quota.setRemainingCount(quota.getRemainingCount() + bonus);
        userQuotaMapper.updateById(quota);
        return quota;
    }

    /**
     * 开始注册前扣减一次配额
     */
    public void deductQuota(Long userId) {
        deductQuota(userId, 1);
    }

    public void deductQuota(Long userId, int amount) {
        if (isAdmin(userId)) {
            return;
        }
        if (amount <= 0) {
            return;
        }
        UserQuota quota = getTodayQuota(userId);
        if (quota.getRemainingCount() < amount) {
            throw new IllegalArgumentException("今日配额已用完，请明天再试");
        }
        quota.setUsedCount(quota.getUsedCount() + amount);
        quota.setRemainingCount(quota.getRemainingCount() - amount);
        userQuotaMapper.updateById(quota);
    }

    /**
     * 注册失败回滚配额
     */
    public void refundQuota(Long userId) {
        refundQuota(userId, 1);
    }

    public void refundQuota(Long userId, int amount) {
        if (isAdmin(userId)) {
            return;
        }
        if (amount <= 0) {
            return;
        }
        UserQuota quota = getTodayQuota(userId);
        if (quota.getUsedCount() <= 0) {
            return;
        }
        quota.setUsedCount(Math.max(0, quota.getUsedCount() - amount));
        quota.setRemainingCount(Math.min(quota.getMaxCount(), quota.getRemainingCount() + amount));
        userQuotaMapper.updateById(quota);
    }

    public void assertSufficientQuota(Long userId, int amount) {
        if (isAdmin(userId) || amount <= 0) {
            return;
        }
        UserQuota quota = getTodayQuota(userId);
        if (quota.getRemainingCount() < amount) {
            throw new IllegalArgumentException("今日剩余配额不足，无法执行该批量任务");
        }
    }
    
    /**
     * 注册成功后，直接清零剩余的所有配额
     */
    public void consumeAllQuota(Long userId) {
        if (isAdmin(userId)) {
            return;
        }
        UserQuota quota = getTodayQuota(userId);
        quota.setRemainingCount(0);
        userQuotaMapper.updateById(quota);
    }

    private boolean isAdmin(Long userId) {
        return authService != null && authService.isAdmin(userId);
    }

    private UserQuota ensureAdminQuota(Long userId) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<UserQuota> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(UserQuota::getUserId, userId)
                .eq(UserQuota::getQuotaDate, today);
        UserQuota quota = userQuotaMapper.selectOne(queryWrapper);
        int unlimited = 999999;
        if (quota == null) {
            quota = new UserQuota();
            quota.setUserId(userId);
            quota.setQuotaDate(today);
            quota.setUsedCount(0);
            quota.setBonusCount(0);
            quota.setMaxCount(unlimited);
            quota.setRemainingCount(unlimited);
            try {
                userQuotaMapper.insert(quota);
                return quota;
            } catch (DuplicateKeyException e) {
                quota = userQuotaMapper.selectOne(queryWrapper);
                if (quota == null) {
                    throw e;
                }
            }
        }
        boolean changed = false;
        if (quota.getMaxCount() == null || quota.getMaxCount() < unlimited) {
            quota.setMaxCount(unlimited);
            changed = true;
        }
        if (quota.getRemainingCount() == null || quota.getRemainingCount() < unlimited) {
            quota.setRemainingCount(unlimited);
            changed = true;
        }
        if (changed) {
            userQuotaMapper.updateById(quota);
        }
        return quota;
    }
}
