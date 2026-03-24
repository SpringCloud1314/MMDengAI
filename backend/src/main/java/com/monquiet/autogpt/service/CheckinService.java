package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.monquiet.autogpt.dto.CheckinResultDTO;
import com.monquiet.autogpt.entity.UserCheckin;
import com.monquiet.autogpt.entity.UserQuota;
import com.monquiet.autogpt.mapper.UserCheckinMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class CheckinService {

    @Autowired
    private UserCheckinMapper userCheckinMapper;

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private WalletService walletService;

    @Transactional(rollbackFor = Exception.class)
    public CheckinResultDTO checkin(Long userId) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<UserCheckin> query = new LambdaQueryWrapper<>();
        query.eq(UserCheckin::getUserId, userId)
                .eq(UserCheckin::getCheckinDate, today);

        UserCheckin existing = userCheckinMapper.selectOne(query);
        if (existing != null) {
            UserQuota quota = quotaService.getTodayQuota(userId);
            return CheckinResultDTO.builder()
                    .checkedIn(false)
                    .bonus(0)
                    .balance(walletService.getBalance(userId))
                    .maxCount(quota.getMaxCount())
                    .remainingCount(quota.getRemainingCount())
                    .build();
        }

        UserCheckin record = new UserCheckin();
        record.setUserId(userId);
        record.setCheckinDate(today);
        int bonus = randomBonusAmount();
        record.setBonusAmount(bonus);
        try {
            userCheckinMapper.insert(record);
        } catch (Exception ignored) {
            UserQuota quota = quotaService.getTodayQuota(userId);
            return CheckinResultDTO.builder()
                    .checkedIn(false)
                    .bonus(0)
                    .balance(walletService.getBalance(userId))
                    .maxCount(quota.getMaxCount())
                    .remainingCount(quota.getRemainingCount())
                    .build();
        }

        UserQuota quota = quotaService.getTodayQuota(userId);
        int balance = walletService.grantCheckinBonus(userId, bonus, record.getId());
        return CheckinResultDTO.builder()
                .checkedIn(true)
                .bonus(bonus)
                .balance(balance)
                .maxCount(quota.getMaxCount())
                .remainingCount(quota.getRemainingCount())
                .build();
    }

    private int randomBonusAmount() {
        int[] weights = {10, 9, 8, 7, 6, 5, 4, 3, 2, 1};
        int totalWeight = 0;
        for (int weight : weights) {
            totalWeight += weight;
        }
        int random = (int) (Math.random() * totalWeight) + 1;
        int cumulative = 0;
        for (int i = 0; i < weights.length; i++) {
            cumulative += weights[i];
            if (random <= cumulative) {
                return i + 1;
            }
        }
        return 1;
    }
}
