package com.monquiet.autogpt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.dto.AccountHistoryDTO;
import com.monquiet.autogpt.dto.AccountPoolEnterResultDTO;
import com.monquiet.autogpt.dto.AccountTokenSummaryDTO;
import com.monquiet.autogpt.dto.RegistrationResult;
import com.monquiet.autogpt.entity.AccountToken;
import com.monquiet.autogpt.entity.RegistrationTask;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.mapper.AccountTokenMapper;
import com.monquiet.autogpt.mapper.RegistrationTaskMapper;
import com.monquiet.autogpt.mapper.UserAccountMapper;
import com.monquiet.autogpt.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class UserAccountService {

    private static final List<String> PLAN_PRIORITY = Arrays.asList("team", "pro", "plus", "free", "unknown");
    private static final DateTimeFormatter DISPLAY_TIME_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final String POOL_STATE_INBOX = "INBOX";
    private static final String POOL_STATE_ACTIVE = "ACTIVE";

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private RegistrationTaskMapper registrationTaskMapper;

    @Autowired
    private AccountTokenMapper accountTokenMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProfileEnvironmentService profileEnvironmentService;

    @Autowired
    private UpstreamAccountRuntimeService upstreamAccountRuntimeService;

    public Long saveAccount(Long userId, RegistrationResult result) {
        if (result == null || result.getEmail() == null || result.getPassword() == null) {
            return null;
        }
        UserAccount account = new UserAccount();
        account.setUserId(userId);
        account.setEmail(result.getEmail());
        account.setPasswordEnc(EncryptionUtil.encrypt(result.getPassword()));
        if (result.getTokenJson() != null && !result.getTokenJson().isEmpty()) {
            account.setTokenJsonEnc(EncryptionUtil.encrypt(result.getTokenJson()));
            account.setAccountId(parseAccountId(result.getTokenJson()));
            account.setTokenType(parseTokenType(result.getTokenJson()));
        }
        account.setStatus("SUCCESS");
        account.setSource("auto");
        if (result.getRegistrationLogId() != null) {
            account.setRegistrationLogId(result.getRegistrationLogId());
        }

        userAccountMapper.insert(account);
        if (initializeProfileFields(account)) {
            userAccountMapper.updateById(account);
        }
        syncAccountToken(account, result.getTokenJson(), "register");
        return account.getId();
    }

    public Long savePendingAccount(Long userId, RegistrationResult result, String status) {
        if (result == null || result.getEmail() == null || result.getPassword() == null) {
            return null;
        }
        String email = result.getEmail();
        LambdaQueryWrapper<UserAccount> query = new LambdaQueryWrapper<>();
        query.eq(UserAccount::getUserId, userId)
                .eq(UserAccount::getEmail, email)
                .last("LIMIT 1");
        UserAccount existing = userAccountMapper.selectOne(query);
        if (existing == null) {
            UserAccount account = new UserAccount();
            account.setUserId(userId);
            account.setEmail(email);
            account.setPasswordEnc(EncryptionUtil.encrypt(result.getPassword()));
            account.setStatus(StringUtils.hasText(status) ? status : "PENDING_TOKEN");
            account.setSource("auto");
            if (result.getRegistrationLogId() != null) {
                account.setRegistrationLogId(result.getRegistrationLogId());
            }
            userAccountMapper.insert(account);
            if (initializeProfileFields(account)) {
                userAccountMapper.updateById(account);
            }
            return account.getId();
        }

        existing.setPasswordEnc(EncryptionUtil.encrypt(result.getPassword()));
        if (StringUtils.hasText(status)) {
            existing.setStatus(status);
        }
        if (result.getRegistrationLogId() != null) {
            existing.setRegistrationLogId(result.getRegistrationLogId());
        }
        userAccountMapper.updateById(existing);
        return existing.getId();
    }

    public List<AccountHistoryDTO> listHistory(Long userId) {
        LambdaQueryWrapper<UserAccount> query = new LambdaQueryWrapper<>();
        query.eq(UserAccount::getUserId, userId);
        query.orderByDesc(UserAccount::getCreatedAt);
        List<UserAccount> accounts = userAccountMapper.selectList(query);
        Map<Long, AccountTokenSummaryDTO> tokenSummaryMap = buildAccountTokenSummaryMap(accounts);

        List<AccountHistoryDTO> result = new ArrayList<>();
        for (UserAccount account : accounts) {
            String password = account.getPasswordEnc() != null
                    ? EncryptionUtil.decrypt(account.getPasswordEnc())
                    : "";
            AccountTokenSummaryDTO tokenSummary = tokenSummaryMap.get(account.getId());
            String expiresAt = tokenSummary != null ? tokenSummary.getExpiresAt() : legacyExpiresAt(account);
            result.add(AccountHistoryDTO.builder()
                    .id(account.getId())
                    .email(account.getEmail())
                    .password(password)
                    .accountId(account.getAccountId())
                    .expiresAt(expiresAt)
                    .createdAt(account.getCreatedAt())
                    .poolState(normalizePoolState(account.getPoolState()))
                    .poolEnteredAt(account.getPoolEnteredAt())
                    .poolSource(account.getPoolSource())
                    .profileKey(account.getProfileKey())
                    .profileStatus(account.getProfileStatus())
                    .lastProfileUsedAt(account.getLastProfileUsedAt())
                    .profilePath(account.getProfilePath())
                    .status("SUCCESS")
                    .primaryPlanType(tokenSummary != null ? tokenSummary.getPrimaryPlanType() : null)
                    .primaryTokenFamily(tokenSummary != null ? tokenSummary.getPrimaryTokenFamily() : null)
                    .tokenCount(tokenSummary != null ? tokenSummary.getTokenCount() : null)
                    .tokenPlanTypes(tokenSummary != null ? tokenSummary.getTokenPlanTypes() : Collections.emptyList())
                    .build());
        }

        LambdaQueryWrapper<RegistrationTask> failedQuery = new LambdaQueryWrapper<>();
        failedQuery.eq(RegistrationTask::getUserId, userId);
        failedQuery.eq(RegistrationTask::getStatus, "FAILED");
        failedQuery.orderByDesc(RegistrationTask::getCreatedAt);
        List<RegistrationTask> failedTasks = registrationTaskMapper.selectList(failedQuery);
        for (RegistrationTask task : failedTasks) {
            result.add(AccountHistoryDTO.builder()
                    .id(task.getId())
                    .email(task.getEmail())
                    .password("")
                    .accountId(null)
                    .expiresAt(null)
                    .createdAt(task.getCreatedAt())
                    .poolState(null)
                    .poolEnteredAt(null)
                    .poolSource(null)
                    .status("FAILED")
                    .errorMessage(task.getErrorMessage())
                    .finishedAt(task.getFinishedAt() != null ? task.getFinishedAt() : task.getUpdatedAt())
                    .build());
        }

        result.sort((a, b) -> {
            if (a.getCreatedAt() == null && b.getCreatedAt() == null) {
                return 0;
            }
            if (a.getCreatedAt() == null) {
                return 1;
            }
            if (b.getCreatedAt() == null) {
                return -1;
            }
            return b.getCreatedAt().compareTo(a.getCreatedAt());
        });
        return result;
    }

    public IPage<AccountHistoryDTO> listHistoryPage(Long userId, int pageNum, int pageSize) {
        List<AccountHistoryDTO> all = listHistory(userId);
        long total = all.size();
        int safePage = Math.max(pageNum, 1);
        int safeSize = Math.max(pageSize, 1);
        int fromIndex = (safePage - 1) * safeSize;
        if (fromIndex >= all.size()) {
            Page<AccountHistoryDTO> emptyPage = new Page<>(safePage, safeSize);
            emptyPage.setTotal(total);
            emptyPage.setRecords(Collections.emptyList());
            return emptyPage;
        }
        int toIndex = Math.min(fromIndex + safeSize, all.size());
        List<AccountHistoryDTO> records = all.subList(fromIndex, toIndex);
        Page<AccountHistoryDTO> page = new Page<>(safePage, safeSize);
        page.setTotal(total);
        page.setRecords(records);
        return page;
    }

    public IPage<AccountHistoryDTO> listValidHistoryPage(Long userId, int pageNum, int pageSize) {
        List<AccountHistoryDTO> all = listHistory(userId).stream()
                .filter(item -> !"FAILED".equals(item.getStatus()))
                .filter(item -> !isTokenExpired(item.getExpiresAt()))
                .collect(java.util.stream.Collectors.toList());
        return paginateAccountHistory(all, pageNum, pageSize);
    }

    public IPage<AccountHistoryDTO> listPooledHistoryPage(Long userId, int pageNum, int pageSize) {
        List<AccountHistoryDTO> all = listHistory(userId).stream()
                .filter(item -> !"FAILED".equals(item.getStatus()))
                .filter(item -> POOL_STATE_ACTIVE.equalsIgnoreCase(normalizePoolState(item.getPoolState())))
                .collect(Collectors.toList());
        return paginateAccountHistory(all, pageNum, pageSize);
    }

    @Transactional
    public AccountPoolEnterResultDTO enterAccountsToPool(Long userId, List<Long> accountIds, String poolSource) {
        if (userId == null) {
            throw new IllegalArgumentException("用户未登录");
        }
        if (accountIds == null || accountIds.isEmpty()) {
            throw new IllegalArgumentException("请选择至少一个账号");
        }

        List<Long> sanitizedIds = accountIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .collect(Collectors.toList());
        if (sanitizedIds.isEmpty()) {
            throw new IllegalArgumentException("请选择至少一个有效账号");
        }

        List<UserAccount> accounts = listAccountsByIds(userId, sanitizedIds);
        int enteredCount = 0;
        int alreadyInPoolCount = 0;
        int skippedCount = Math.max(0, sanitizedIds.size() - accounts.size());
        LocalDateTime now = LocalDateTime.now();
        List<Long> pooledAccountIds = new ArrayList<>();

        for (UserAccount account : accounts) {
            if (account == null || "FAILED".equalsIgnoreCase(account.getStatus())) {
                skippedCount++;
                continue;
            }

            String tokenJson = getTokenJson(userId, account.getId());
            if (!StringUtils.hasText(tokenJson)) {
                skippedCount++;
                continue;
            }

            if (POOL_STATE_ACTIVE.equalsIgnoreCase(normalizePoolState(account.getPoolState()))) {
                alreadyInPoolCount++;
            } else {
                account.setPoolState(POOL_STATE_ACTIVE);
                account.setPoolEnteredAt(now);
                account.setPoolSource(trimToNull(poolSource));
                userAccountMapper.updateById(account);
                enteredCount++;
            }

            pooledAccountIds.add(account.getId());
            upstreamAccountRuntimeService.initIfAbsent(userId, account.getId(), parseTokenFamily(tokenJson));
        }

        return AccountPoolEnterResultDTO.builder()
                .requestedCount(sanitizedIds.size())
                .enteredCount(enteredCount)
                .alreadyInPoolCount(alreadyInPoolCount)
                .skippedCount(skippedCount)
                .pooledAccountIds(pooledAccountIds)
                .build();
    }

    public String getTokenJson(Long userId, Long accountId) {
        UserAccount account = getAccount(userId, accountId);
        if (account == null) {
            return null;
        }
        AccountToken preferredToken = getPreferredAccountToken(account.getId());
        if (preferredToken != null && StringUtils.hasText(preferredToken.getTokenJsonEnc())) {
            return EncryptionUtil.decrypt(preferredToken.getTokenJsonEnc());
        }
        if (!StringUtils.hasText(account.getTokenJsonEnc())) {
            return null;
        }
        return EncryptionUtil.decrypt(account.getTokenJsonEnc());
    }

    public UserAccount getAccount(Long userId, Long accountId) {
        QueryWrapper<UserAccount> query = new QueryWrapper<>();
        query.eq("id", accountId).eq("user_id", userId);
        return userAccountMapper.selectOne(query);
    }

    public List<UserAccount> listAccountsByIds(Long userId, List<Long> accountIds) {
        if (userId == null || accountIds == null || accountIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> sanitizedIds = accountIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .collect(Collectors.toList());
        if (sanitizedIds.isEmpty()) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<UserAccount> query = new LambdaQueryWrapper<>();
        query.eq(UserAccount::getUserId, userId)
                .in(UserAccount::getId, sanitizedIds);
        return userAccountMapper.selectList(query);
    }

    public UserAccount getAccountByEmail(Long userId, String email) {
        if (email == null || email.trim().isEmpty()) {
            return null;
        }
        QueryWrapper<UserAccount> query = new QueryWrapper<>();
        query.eq("user_id", userId).eq("email", email.trim().toLowerCase(Locale.ROOT));
        return userAccountMapper.selectOne(query);
    }

    public UserAccount getLatestTokenAccount(Long userId) {
        LambdaQueryWrapper<UserAccount> query = new LambdaQueryWrapper<>();
        query.eq(UserAccount::getUserId, userId)
                .isNotNull(UserAccount::getTokenJsonEnc)
                .orderByDesc(UserAccount::getCreatedAt)
                .last("LIMIT 1");
        return userAccountMapper.selectOne(query);
    }

    public Long saveSyncAccount(Long userId, String email, String password, String status) {
        if (userId == null || email == null || email.trim().isEmpty() || password == null) {
            return null;
        }
        UserAccount account = new UserAccount();
        account.setUserId(userId);
        account.setEmail(email.trim().toLowerCase(Locale.ROOT));
        account.setPasswordEnc(EncryptionUtil.encrypt(password));
        account.setStatus(status != null && !status.trim().isEmpty() ? status.trim() : "IMPORTED");
        account.setSource("sync");
        account.setTokenType("codex");
        userAccountMapper.insert(account);
        if (initializeProfileFields(account)) {
            userAccountMapper.updateById(account);
        }
        return account.getId();
    }

    @Transactional
    public Long upsertImportedTokenAccount(Long userId,
                                           String email,
                                           String password,
                                           String tokenJson,
                                           String status,
                                           String source) {
        if (userId == null || !StringUtils.hasText(email) || !StringUtils.hasText(tokenJson)) {
            throw new IllegalArgumentException("导入账号信息不完整");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String normalizedPassword = StringUtils.hasText(password) ? password.trim() : "IMPORTED_TOKEN_ONLY";

        UserAccount existing = getAccountByEmail(userId, normalizedEmail);
        UserAccount account = existing != null ? existing : new UserAccount();
        account.setUserId(userId);
        account.setEmail(normalizedEmail);
        if (!StringUtils.hasText(account.getPasswordEnc())) {
            account.setPasswordEnc(EncryptionUtil.encrypt(normalizedPassword));
        }
        account.setTokenJsonEnc(EncryptionUtil.encrypt(tokenJson));
        account.setAccountId(parseAccountId(tokenJson));
        account.setTokenType(parseTokenType(tokenJson));
        if (existing == null || !StringUtils.hasText(account.getStatus()) || "FAILED".equalsIgnoreCase(account.getStatus())) {
            account.setStatus(StringUtils.hasText(status) ? status.trim() : "IMPORTED");
        }
        account.setSource(StringUtils.hasText(source) ? source.trim() : "proxy-import");

        if (existing == null) {
            userAccountMapper.insert(account);
        } else {
            userAccountMapper.updateById(account);
        }
        if (initializeProfileFields(account)) {
            userAccountMapper.updateById(account);
        }
        syncAccountToken(account, tokenJson, account.getSource());
        return account.getId();
    }

    private boolean initializeProfileFields(UserAccount account) {
        if (account == null || account.getId() == null) {
            return false;
        }
        boolean changed = false;
        if (!StringUtils.hasText(account.getProfileKey())) {
            account.setProfileKey("account-" + account.getId());
            changed = true;
        }
        if (!StringUtils.hasText(account.getProfileStatus())) {
            account.setProfileStatus("READY");
            changed = true;
        }
        if (!StringUtils.hasText(account.getProfilePath())) {
            account.setProfilePath(profileEnvironmentService.buildProfilePath(account.getId()));
            changed = true;
        }
        return changed;
    }

    private String legacyExpiresAt(UserAccount account) {
        if (account == null || !StringUtils.hasText(account.getTokenJsonEnc())) {
            return null;
        }
        return parseExpiredAt(EncryptionUtil.decrypt(account.getTokenJsonEnc()));
    }

    public Map<Long, AccountTokenSummaryDTO> buildAccountTokenSummaryMap(List<UserAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> accountIds = accounts.stream()
                .map(UserAccount::getId)
                .filter(Objects::nonNull)
                .toList();
        if (accountIds.isEmpty()) {
            return Collections.emptyMap();
        }

        LambdaQueryWrapper<AccountToken> query = new LambdaQueryWrapper<>();
        query.in(AccountToken::getUserAccountId, accountIds);
        List<AccountToken> tokens = accountTokenMapper.selectList(query);

        Map<Long, List<AccountToken>> grouped = tokens.stream()
                .collect(Collectors.groupingBy(AccountToken::getUserAccountId));

        Map<Long, AccountTokenSummaryDTO> summaryMap = new LinkedHashMap<>();
        for (UserAccount account : accounts) {
            List<AccountToken> accountTokens = grouped.getOrDefault(account.getId(), Collections.emptyList());
            AccountTokenSummaryDTO summary = buildAccountTokenSummary(account, accountTokens);
            if (summary != null) {
                summaryMap.put(account.getId(), summary);
            }
        }
        return summaryMap;
    }

    private AccountTokenSummaryDTO buildAccountTokenSummary(UserAccount account, List<AccountToken> accountTokens) {
        List<AccountToken> validTokens = accountTokens == null
                ? Collections.emptyList()
                : accountTokens.stream()
                .filter(token -> StringUtils.hasText(token.getTokenJsonEnc()))
                .toList();

        if (!validTokens.isEmpty()) {
            List<String> planTypes = validTokens.stream()
                    .map(this::resolvePlanType)
                    .filter(StringUtils::hasText)
                    .distinct()
                    .sorted(this::comparePlanPriority)
                    .toList();

            AccountToken preferred = validTokens.stream()
                    .sorted(this::comparePreferredToken)
                    .findFirst()
                    .orElse(null);

            return AccountTokenSummaryDTO.builder()
                    .primaryPlanType(preferred != null ? resolvePlanType(preferred) : "unknown")
                    .primaryTokenFamily(preferred != null ? resolveTokenFamily(preferred) : null)
                    .expiresAt(preferred != null ? resolveExpiresAt(preferred) : null)
                    .tokenCount(validTokens.size())
                    .tokenPlanTypes(planTypes)
                    .build();
        }

        if (account != null && StringUtils.hasText(account.getTokenJsonEnc())) {
            String tokenJson = EncryptionUtil.decrypt(account.getTokenJsonEnc());
            String planType = parsePlanType(tokenJson);
            return AccountTokenSummaryDTO.builder()
                    .primaryPlanType(normalizePlanType(planType))
                    .primaryTokenFamily(normalizeTokenFamily(parseTokenFamily(tokenJson)))
                    .expiresAt(parseExpiredAt(tokenJson))
                    .tokenCount(1)
                    .tokenPlanTypes(Collections.singletonList(normalizePlanType(planType)))
                    .build();
        }
        return null;
    }

    private int comparePreferredToken(AccountToken left, AccountToken right) {
        int planCompare = comparePlanPriority(
                resolvePlanType(left),
                resolvePlanType(right)
        );
        if (planCompare != 0) {
            return planCompare;
        }
        LocalDateTime leftUpdated = left != null ? left.getUpdatedAt() : null;
        LocalDateTime rightUpdated = right != null ? right.getUpdatedAt() : null;
        if (leftUpdated == null && rightUpdated == null) {
            return 0;
        }
        if (leftUpdated == null) {
            return 1;
        }
        if (rightUpdated == null) {
            return -1;
        }
        return rightUpdated.compareTo(leftUpdated);
    }

    private int comparePlanPriority(String left, String right) {
        return Integer.compare(planPriorityIndex(left), planPriorityIndex(right));
    }

    private int planPriorityIndex(String planType) {
        String normalized = normalizePlanType(planType);
        int index = PLAN_PRIORITY.indexOf(normalized);
        return index >= 0 ? index : PLAN_PRIORITY.size();
    }

    private String formatLocalDateTime(LocalDateTime value) {
        return value == null ? null : DISPLAY_TIME_FORMATTER.format(value);
    }

    private AccountToken getPreferredAccountToken(Long accountId) {
        if (accountId == null) {
            return null;
        }
        LambdaQueryWrapper<AccountToken> query = new LambdaQueryWrapper<>();
        query.eq(AccountToken::getUserAccountId, accountId);
        List<AccountToken> tokens = accountTokenMapper.selectList(query);
        return tokens.stream()
                .filter(token -> StringUtils.hasText(token.getTokenJsonEnc()))
                .sorted(this::comparePreferredToken)
                .findFirst()
                .orElse(null);
    }

    private String resolvePlanType(AccountToken token) {
        if (token == null) {
            return "unknown";
        }
        String stored = normalizePlanType(token.getPlanType());
        if (!"unknown".equals(stored)) {
            return stored;
        }
        if (!StringUtils.hasText(token.getTokenJsonEnc())) {
            return stored;
        }
        return parsePlanType(EncryptionUtil.decrypt(token.getTokenJsonEnc()));
    }

    private String resolveTokenFamily(AccountToken token) {
        if (token == null) {
            return null;
        }
        String stored = normalizeTokenFamily(token.getTokenFamily());
        if (StringUtils.hasText(stored) && !"codex".equals(stored)) {
            return stored;
        }
        if (!StringUtils.hasText(token.getTokenJsonEnc())) {
            return stored;
        }
        return normalizeTokenFamily(parseTokenFamily(EncryptionUtil.decrypt(token.getTokenJsonEnc())));
    }

    private String resolveExpiresAt(AccountToken token) {
        if (token == null) {
            return null;
        }
        if (token.getExpiresAt() != null) {
            return formatLocalDateTime(token.getExpiresAt());
        }
        if (!StringUtils.hasText(token.getTokenJsonEnc())) {
            return null;
        }
        return parseExpiredAt(EncryptionUtil.decrypt(token.getTokenJsonEnc()));
    }

    private void syncAccountToken(UserAccount account, String tokenJson, String source) {
        if (account == null || account.getId() == null || !StringUtils.hasText(tokenJson)) {
            return;
        }
        String tokenFamily = normalizeTokenFamily(parseTokenFamily(tokenJson));
        String planType = normalizePlanType(parsePlanType(tokenJson));

        LambdaQueryWrapper<AccountToken> query = new LambdaQueryWrapper<>();
        query.eq(AccountToken::getUserAccountId, account.getId())
                .eq(AccountToken::getTokenFamily, tokenFamily)
                .eq(AccountToken::getPlanType, planType)
                .last("LIMIT 1");
        AccountToken existing = accountTokenMapper.selectOne(query);

        AccountToken token = existing != null ? existing : new AccountToken();
        token.setUserId(account.getUserId());
        token.setUserAccountId(account.getId());
        token.setTokenFamily(tokenFamily);
        token.setPlanType(planType);
        token.setTokenJsonEnc(EncryptionUtil.encrypt(tokenJson));
        token.setAccountId(parseAccountId(tokenJson));
        token.setEmail(account.getEmail());
        token.setExpiresAt(parseExpiredAtDateTime(tokenJson));
        token.setRefreshTokenExists(StringUtils.hasText(parseRefreshToken(tokenJson)));
        token.setSource(StringUtils.hasText(source) ? source : "unknown");

        if (existing == null) {
            accountTokenMapper.insert(token);
            return;
        }
        accountTokenMapper.updateById(token);
    }

    private String parseAccountId(String tokenJson) {
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("account_id")) {
                return root.get("account_id").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String parseTokenType(String tokenJson) {
        return parseTokenFamily(tokenJson);
    }

    public String parseTokenFamily(String tokenJson) {
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("type")) {
                return normalizeTokenFamily(root.get("type").asText());
            }
        } catch (Exception ignored) {
        }
        return "codex";
    }

    public String normalizeTokenFamily(String tokenFamily) {
        if (!StringUtils.hasText(tokenFamily)) {
            return "codex";
        }
        return tokenFamily.trim().replaceAll("[^A-Za-z0-9_-]+", "-").toLowerCase(Locale.ROOT);
    }

    public String parsePlanType(String tokenJson) {
        String idToken = parseIdToken(tokenJson);
        if (!StringUtils.hasText(idToken)) {
            return "unknown";
        }
        JsonNode claims = jwtClaimsNoVerify(idToken);
        JsonNode auth = claims.path("https://api.openai.com/auth");
        if (auth.has("chatgpt_plan_type")) {
            return normalizePlanType(auth.path("chatgpt_plan_type").asText(""));
        }
        return "unknown";
    }

    public String normalizePlanType(String planType) {
        if (!StringUtils.hasText(planType)) {
            return "unknown";
        }
        String normalized = planType.trim().replaceAll("[^A-Za-z0-9]+", "-").toLowerCase(Locale.ROOT);
        normalized = normalized.replaceAll("^-+|-+$", "");
        return normalized.isEmpty() ? "unknown" : normalized;
    }

    public String parseExpiredAt(String tokenJson) {
        if (tokenJson == null || tokenJson.isEmpty()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("expired")) {
                return root.get("expired").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public LocalDateTime parseExpiredAtDateTime(String tokenJson) {
        Instant expiresInstant = parseInstant(parseExpiredAt(tokenJson));
        if (expiresInstant == null) {
            return null;
        }
        return LocalDateTime.ofInstant(expiresInstant, ZoneId.systemDefault());
    }

    public String parseAccessToken(String tokenJson) {
        if (tokenJson == null || tokenJson.isEmpty()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("access_token")) {
                return root.get("access_token").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public String parseIdToken(String tokenJson) {
        if (!StringUtils.hasText(tokenJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("id_token")) {
                return root.get("id_token").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public String parseCodexPlanType(String tokenJson) {
        return normalizePlanTypeForFilename(parsePlanType(tokenJson));
    }

    public String normalizePlanTypeForFilename(String planType) {
        String normalized = normalizePlanType(planType);
        if (!StringUtils.hasText(normalized) || "unknown".equals(normalized)) {
            return "";
        }
        return normalized;
    }

    public String parseRefreshToken(String tokenJson) {
        if (tokenJson == null || tokenJson.isEmpty()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(tokenJson);
            if (root.has("refresh_token")) {
                return root.get("refresh_token").asText();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private JsonNode jwtClaimsNoVerify(String token) {
        if (!StringUtils.hasText(token)) {
            return objectMapper.createObjectNode();
        }
        String[] parts = token.split("\\.");
        if (parts.length < 2) {
            return objectMapper.createObjectNode();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(padBase64(parts[1]));
            return objectMapper.readTree(decoded);
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
    }

    private String padBase64(String value) {
        int mod = value.length() % 4;
        if (mod == 2) {
            return value + "==";
        }
        if (mod == 3) {
            return value + "=";
        }
        if (mod == 1) {
            return value + "===";
        }
        return value;
    }

    public void updateToken(UserAccount account, String tokenJson) {
        if (account == null || tokenJson == null) {
            return;
        }
        account.setTokenJsonEnc(EncryptionUtil.encrypt(tokenJson));
        account.setAccountId(parseAccountId(tokenJson));
        account.setTokenType(parseTokenType(tokenJson));
        userAccountMapper.updateById(account);
        syncAccountToken(account, tokenJson, "refresh");
    }

    private boolean isTokenExpired(String expiresAt) {
        if (expiresAt == null || expiresAt.trim().isEmpty()) {
            return true;
        }
        Instant expiresInstant = parseInstant(expiresAt.trim());
        if (expiresInstant == null) {
            return true;
        }
        return Instant.now().isAfter(expiresInstant);
    }

    private IPage<AccountHistoryDTO> paginateAccountHistory(List<AccountHistoryDTO> all, int pageNum, int pageSize) {
        long total = all.size();
        int safePage = Math.max(pageNum, 1);
        int safeSize = Math.max(pageSize, 1);
        int fromIndex = (safePage - 1) * safeSize;
        if (fromIndex >= all.size()) {
            Page<AccountHistoryDTO> emptyPage = new Page<>(safePage, safeSize);
            emptyPage.setTotal(total);
            emptyPage.setRecords(Collections.emptyList());
            return emptyPage;
        }
        int toIndex = Math.min(fromIndex + safeSize, all.size());
        List<AccountHistoryDTO> records = all.subList(fromIndex, toIndex);
        Page<AccountHistoryDTO> page = new Page<>(safePage, safeSize);
        page.setTotal(total);
        page.setRecords(records);
        return page;
    }

    private String normalizePoolState(String poolState) {
        if (!StringUtils.hasText(poolState)) {
            return POOL_STATE_INBOX;
        }
        return poolState.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private Instant parseInstant(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        String normalized = raw.contains(" ") ? raw.replace(" ", "T") : raw;
        try {
            return Instant.parse(normalized);
        } catch (Exception ignored) {
        }
        try {
            LocalDateTime local = LocalDateTime.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            return local.toInstant(ZoneOffset.UTC);
        } catch (Exception ignored) {
        }
        return null;
    }
}
