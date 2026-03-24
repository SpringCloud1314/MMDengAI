package com.monquiet.autogpt.service;

import com.monquiet.autogpt.dto.PaymentCheckoutRequest;
import com.monquiet.autogpt.dto.PaymentCheckoutResponse;
import com.monquiet.autogpt.dto.ProfileSessionResponse;
import com.monquiet.autogpt.dto.ProfileTeamEntryRequest;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.UserAccountMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AccountProfileService {

    private static final String PROFILE_STATUS_READY = "READY";
    private static final String PROFILE_STATUS_LOGGED_IN = "LOGGED_IN";

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private ProfileEnvironmentService profileEnvironmentService;

    @Autowired
    private PaymentCheckoutService paymentCheckoutService;

    public ProfileSessionResponse prepareProfile(Long userId, Long accountId) {
        UserAccount account = requireAccount(userId, accountId);
        boolean changed = normalizeProfileFields(account);
        profileEnvironmentService.ensureProfileDirectory(account.getProfilePath());
        if (changed) {
            userAccountMapper.updateById(account);
        }
        return toResponse(account, "profile 已准备完成");
    }

    public ProfileSessionResponse getProfileStatus(Long userId, Long accountId) {
        UserAccount account = requireAccount(userId, accountId);
        boolean changed = normalizeProfileFields(account);
        profileEnvironmentService.ensureProfileDirectory(account.getProfilePath());
        if (changed) {
            userAccountMapper.updateById(account);
        }
        return toResponse(account, null);
    }

    public ProfileSessionResponse resetProfile(Long userId, Long accountId) {
        UserAccount account = requireAccount(userId, accountId);
        account.setProfileKey(buildProfileKey(account.getId()));
        account.setProfileStatus(PROFILE_STATUS_READY);
        account.setProfilePath(buildProfilePath(account.getId()));
        account.setLastProfileUsedAt(null);
        profileEnvironmentService.resetProfileDirectory(account.getProfilePath());
        userAccountMapper.updateById(account);
        return toResponse(account, "profile 已重置");
    }

    public ProfileSessionResponse createLoginEntry(Long userId, Long accountId) {
        UserAccount account = requireAccount(userId, accountId);
        boolean changed = normalizeProfileFields(account);
        account.setLastProfileUsedAt(LocalDateTime.now());
        changed = true;
        profileEnvironmentService.ensureProfileDirectory(account.getProfilePath());
        if (changed) {
            userAccountMapper.updateById(account);
        }
        return ProfileSessionResponse.builder()
                .accountId(account.getId())
                .email(account.getEmail())
                .profileKey(account.getProfileKey())
                .profileStatus(account.getProfileStatus())
                .profilePath(account.getProfilePath())
                .lastProfileUsedAt(account.getLastProfileUsedAt())
                .loginUrl(profileEnvironmentService.getLoginUrl())
                .launchMode(profileEnvironmentService.getLaunchMode())
                .launchSupported(profileEnvironmentService.isLaunchSupported())
                .helperRequired(true)
                .helperAction("OPEN_LOGIN")
                .helperPayload(buildHelperPayload("OPEN_LOGIN", account, profileEnvironmentService.getLoginUrl()))
                .message(profileEnvironmentService.isLaunchSupported()
                        ? "请在该账号独立环境中完成登录"
                        : "当前 Web 架构尚不能强制在独立 profile 中直接启动浏览器，当前仅返回登录入口与 profile 信息")
                .build();
    }

    public ProfileSessionResponse markLoggedIn(Long userId, Long accountId) {
        UserAccount account = requireAccount(userId, accountId);
        boolean changed = normalizeProfileFields(account);
        account.setProfileStatus(PROFILE_STATUS_LOGGED_IN);
        account.setLastProfileUsedAt(LocalDateTime.now());
        profileEnvironmentService.ensureProfileDirectory(account.getProfilePath());
        changed = true;
        if (changed) {
            userAccountMapper.updateById(account);
        }
        return toResponse(account, "已标记为登录完成");
    }

    public ProfileSessionResponse createTeamEntry(Long userId, Long accountId, ProfileTeamEntryRequest request) {
        UserAccount account = requireAccount(userId, accountId);
        boolean changed = normalizeProfileFields(account);
        profileEnvironmentService.ensureProfileDirectory(account.getProfilePath());
        account.setLastProfileUsedAt(LocalDateTime.now());
        changed = true;
        if (changed) {
            userAccountMapper.updateById(account);
        }

        PaymentCheckoutRequest checkoutRequest = new PaymentCheckoutRequest();
        checkoutRequest.setAccountId(accountId);
        checkoutRequest.setForceRefresh(request != null ? request.getForceRefresh() : null);
        PaymentCheckoutResponse checkout = paymentCheckoutService.createTeamCheckout(userId, checkoutRequest);

        return ProfileSessionResponse.builder()
                .accountId(account.getId())
                .email(account.getEmail())
                .profileKey(account.getProfileKey())
                .profileStatus(account.getProfileStatus())
                .profilePath(account.getProfilePath())
                .lastProfileUsedAt(account.getLastProfileUsedAt())
                .loginUrl(profileEnvironmentService.getLoginUrl())
                .launchMode(profileEnvironmentService.getLaunchMode())
                .launchSupported(profileEnvironmentService.isLaunchSupported())
                .checkoutUrl(checkout.getUrl())
                .helperRequired(true)
                .helperAction("OPEN_CHECKOUT")
                .helperPayload(buildHelperPayload("OPEN_CHECKOUT", account, checkout.getUrl()))
                .message(profileEnvironmentService.isLaunchSupported()
                        ? "Team 入口已准备完成"
                        : "Team 链接已生成，但当前 Web 架构仍无法强制在独立 profile 中打开，只能在当前浏览器中打开")
                .build();
    }

    private UserAccount requireAccount(Long userId, Long accountId) {
        UserAccount account = userAccountService.getAccount(userId, accountId);
        if (account == null) {
            throw new IllegalArgumentException("账号不存在");
        }
        return account;
    }

    private boolean normalizeProfileFields(UserAccount account) {
        boolean changed = false;
        if (!StringUtils.hasText(account.getProfileKey())) {
            account.setProfileKey(buildProfileKey(account.getId()));
            changed = true;
        }
        if (!StringUtils.hasText(account.getProfileStatus())) {
            account.setProfileStatus(PROFILE_STATUS_READY);
            changed = true;
        }
        if (!StringUtils.hasText(account.getProfilePath())) {
            account.setProfilePath(buildProfilePath(account.getId()));
            changed = true;
        }
        return changed;
    }

    private String buildProfileKey(Long accountId) {
        return "account-" + accountId;
    }

    private String buildProfilePath(Long accountId) {
        return profileEnvironmentService.buildProfilePath(accountId);
    }

    private ProfileSessionResponse toResponse(UserAccount account, String message) {
        return ProfileSessionResponse.builder()
                .accountId(account.getId())
                .email(account.getEmail())
                .profileKey(account.getProfileKey())
                .profileStatus(account.getProfileStatus())
                .profilePath(account.getProfilePath())
                .lastProfileUsedAt(account.getLastProfileUsedAt())
                .loginUrl(profileEnvironmentService.getLoginUrl())
                .launchMode(profileEnvironmentService.getLaunchMode())
                .launchSupported(profileEnvironmentService.isLaunchSupported())
                .message(message)
                .build();
    }

    private Map<String, Object> buildHelperPayload(String action, UserAccount account, String url) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put("accountId", account.getId());
        payload.put("profileKey", account.getProfileKey());
        payload.put("browser", "chrome");
        payload.put("url", url);
        return payload;
    }
}
