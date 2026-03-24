package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.monquiet.autogpt.dto.WalletSummaryDTO;
import com.monquiet.autogpt.entity.ActivationKey;
import com.monquiet.autogpt.entity.UserCheckin;
import com.monquiet.autogpt.entity.UserWallet;
import com.monquiet.autogpt.entity.WalletTransaction;
import com.monquiet.autogpt.mapper.UserCheckinMapper;
import com.monquiet.autogpt.mapper.UserWalletMapper;
import com.monquiet.autogpt.mapper.WalletTransactionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.Objects;

@Service
public class WalletService {

    public static final int EXECUTION_COST = 1;
    public static final int KEY_REDEEM_VALUE = 1;
    private static final int ADMIN_BALANCE = 999999;

    @Autowired
    private UserWalletMapper userWalletMapper;

    @Autowired
    private WalletTransactionMapper walletTransactionMapper;

    @Autowired
    private KeyValidationService keyValidationService;

    @Autowired
    private UserCheckinMapper userCheckinMapper;

    @Autowired
    private AuthService authService;

    public WalletSummaryDTO getSummary(Long userId) {
        return WalletSummaryDTO.builder()
                .balance(getBalance(userId))
                .checkedInToday(hasCheckedInToday(userId))
                .executionCost(EXECUTION_COST)
                .keyRedeemValue(KEY_REDEEM_VALUE)
                .build();
    }

    public int getBalance(Long userId) {
        if (isAdmin(userId)) {
            return ADMIN_BALANCE;
        }
        return ensureWallet(userId).getBalance();
    }

    public void assertSufficientBalance(Long userId, int requiredAmount) {
        if (isAdmin(userId) || requiredAmount <= 0) {
            return;
        }
        int balance = getBalance(userId);
        if (balance < requiredAmount) {
            throw new IllegalArgumentException("余额不足，无法执行该批量任务");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public WalletSummaryDTO redeemKey(Long userId, String keyValue) {
        if (!StringUtils.hasText(keyValue)) {
            throw new IllegalArgumentException("Key 不能为空");
        }
        ActivationKey key = keyValidationService.validateAndConsume(userId, keyValue.trim());
        increaseBalance(userId, KEY_REDEEM_VALUE, "KEY_REDEEM", "ACTIVATION_KEY", key.getId(), "Activation Key 兑换余额");
        return getSummary(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deductExecutionCredit(Long userId, Long taskId) {
        deductExecutionCredit(userId, taskId, EXECUTION_COST);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deductExecutionCredit(Long userId, Long taskId, int amount) {
        if (isAdmin(userId)) {
            return;
        }
        if (amount <= 0) {
            return;
        }
        changeBalance(userId, -amount, "EXECUTION_DEBIT", "REGISTRATION_TASK", taskId, amount == 1 ? "发起注册任务扣费" : "发起批量注册任务扣费");
    }

    @Transactional(rollbackFor = Exception.class)
    public void refundExecutionCredit(Long userId, Long taskId) {
        if (isAdmin(userId)) {
            return;
        }
        increaseBalance(userId, EXECUTION_COST, "EXECUTION_REFUND", "REGISTRATION_TASK", taskId, "注册失败退回余额");
    }

    @Transactional(rollbackFor = Exception.class)
    public int grantCheckinBonus(Long userId, int bonus, Long checkinId) {
        if (bonus <= 0 || isAdmin(userId)) {
            return getBalance(userId);
        }
        return increaseBalance(userId, bonus, "CHECKIN_BONUS", "USER_CHECKIN", checkinId, "每日签到奖励");
    }

    public boolean hasCheckedInToday(Long userId) {
        if (userId == null || isAdmin(userId)) {
            return false;
        }
        LambdaQueryWrapper<UserCheckin> query = new LambdaQueryWrapper<>();
        query.eq(UserCheckin::getUserId, userId)
                .eq(UserCheckin::getCheckinDate, LocalDate.now());
        return userCheckinMapper.selectCount(query) > 0;
    }

    private int increaseBalance(Long userId, int amount, String type, String referenceType, Long referenceId, String description) {
        return changeBalance(userId, amount, type, referenceType, referenceId, description);
    }

    private int changeBalance(Long userId, int delta, String type, String referenceType, Long referenceId, String description) {
        if (!StringUtils.hasText(type)) {
            throw new IllegalArgumentException("流水类型不能为空");
        }
        for (int i = 0; i < 3; i++) {
            UserWallet wallet = ensureWallet(userId);
            int currentBalance = wallet.getBalance() != null ? wallet.getBalance() : 0;
            int nextBalance = currentBalance + delta;
            if (nextBalance < 0) {
                throw new IllegalArgumentException("余额不足，请先兑换 Key 或签到领取奖励");
            }

            LambdaUpdateWrapper<UserWallet> update = new LambdaUpdateWrapper<>();
            update.eq(UserWallet::getId, wallet.getId())
                    .eq(UserWallet::getBalance, currentBalance)
                    .set(UserWallet::getBalance, nextBalance);
            int updated = userWalletMapper.update(null, update);
            if (updated == 0) {
                continue;
            }

            WalletTransaction transaction = new WalletTransaction();
            transaction.setUserId(userId);
            transaction.setChangeAmount(delta);
            transaction.setBalanceAfter(nextBalance);
            transaction.setTransactionType(type);
            transaction.setReferenceType(referenceType);
            transaction.setReferenceId(referenceId);
            transaction.setDescription(description);
            walletTransactionMapper.insert(transaction);
            return nextBalance;
        }
        throw new IllegalStateException("余额更新失败，请稍后重试");
    }

    private UserWallet ensureWallet(Long userId) {
        LambdaQueryWrapper<UserWallet> query = new LambdaQueryWrapper<>();
        query.eq(UserWallet::getUserId, userId);
        UserWallet wallet = userWalletMapper.selectOne(query);
        if (wallet != null) {
            if (wallet.getBalance() == null) {
                wallet.setBalance(0);
                userWalletMapper.updateById(wallet);
            }
            return wallet;
        }

        UserWallet fresh = new UserWallet();
        fresh.setUserId(userId);
        fresh.setBalance(0);
        try {
            userWalletMapper.insert(fresh);
            return fresh;
        } catch (DuplicateKeyException e) {
            UserWallet existing = userWalletMapper.selectOne(query);
            if (existing != null) {
                existing.setBalance(Objects.requireNonNullElse(existing.getBalance(), 0));
                return existing;
            }
            throw e;
        }
    }

    private boolean isAdmin(Long userId) {
        return authService != null && authService.isAdmin(userId);
    }
}
