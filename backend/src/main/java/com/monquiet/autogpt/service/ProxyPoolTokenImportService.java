package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.config.ProxyPoolTokenImportConfigProperties;
import com.monquiet.autogpt.dto.AccountPoolEnterResultDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportConfigDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportPreviewDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportPreviewItemDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportResultDTO;
import com.monquiet.autogpt.entity.UserAccount;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class ProxyPoolTokenImportService {

    private static final String IMPORT_SOURCE = "proxy-import";
    private static final String IMPORT_STATUS = "IMPORTED";
    private static final String IMPORT_PASSWORD = "IMPORTED_TOKEN_ONLY";

    @Autowired
    private ProxyPoolTokenImportConfigProperties properties;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountService userAccountService;

    public ProxyPoolTokenImportConfigDTO getConfig(Long merchantUserId) {
        DirectoryContext directoryContext = resolveDirectoryContext(merchantUserId);
        Path rootDir = directoryContext.getRootDir();
        Path merchantDir = directoryContext.getMerchantDir();
        return ProxyPoolTokenImportConfigDTO.builder()
                .configured(rootDir != null)
                .rootDirectoryExists(directoryContext.isRootDirectoryExists())
                .merchantDirectoryExists(directoryContext.isMerchantDirectoryExists())
                .tokenImportDir(rootDir != null ? rootDir.toString() : null)
                .merchantDirectory(merchantDir != null ? merchantDir.toString() : null)
                .expectedLayout("<token-import-dir>/<merchantUserId>/*.json")
                .build();
    }

    public ProxyPoolTokenImportPreviewDTO preview(Long merchantUserId) {
        DirectoryContext directoryContext = resolveDirectoryContext(merchantUserId);
        if (!directoryContext.isConfigured()) {
            return emptyPreview(false, false, null, false);
        }
        if (!directoryContext.isMerchantDirectoryExists()) {
            return emptyPreview(true, directoryContext.isRootDirectoryExists(), directoryContext.getMerchantDir(), false);
        }
        List<ImportPreviewItem> items = analyzeFiles(merchantUserId, directoryContext, null);
        return buildPreview(directoryContext, items);
    }

    public ProxyPoolTokenImportResultDTO confirm(Long merchantUserId, List<String> relativePaths) {
        DirectoryContext directoryContext = resolveDirectoryContext(merchantUserId);
        if (!directoryContext.isConfigured()) {
            return emptyResult(false, false, null, false);
        }
        if (!directoryContext.isMerchantDirectoryExists()) {
            return emptyResult(true, directoryContext.isRootDirectoryExists(), directoryContext.getMerchantDir(), false);
        }

        List<ImportPreviewItem> items = analyzeFiles(merchantUserId, directoryContext, relativePaths);
        int created = 0;
        int updated = 0;
        int skipped = 0;
        Set<Long> importedAccountIds = new LinkedHashSet<>();

        for (ImportPreviewItem item : items) {
            if (item == null || !item.isImportable() || !StringUtils.hasText(item.getTokenJson()) || !StringUtils.hasText(item.getEmail())) {
                skipped++;
                continue;
            }
            Long accountId = userAccountService.upsertImportedTokenAccount(
                    merchantUserId,
                    item.getEmail(),
                    IMPORT_PASSWORD,
                    item.getTokenJson(),
                    IMPORT_STATUS,
                    IMPORT_SOURCE
            );
            importedAccountIds.add(accountId);
            if ("CREATE".equals(item.getAction())) {
                created++;
            } else {
                updated++;
            }
        }

        AccountPoolEnterResultDTO poolEnterResult = emptyPoolResult();
        if (!importedAccountIds.isEmpty()) {
            poolEnterResult = userAccountService.enterAccountsToPool(merchantUserId, new ArrayList<>(importedAccountIds), IMPORT_SOURCE);
        }

        return ProxyPoolTokenImportResultDTO.builder()
                .configured(true)
                .rootDirectoryExists(directoryContext.isRootDirectoryExists())
                .merchantDirectoryExists(true)
                .merchantDirectory(directoryContext.getMerchantDir().toString())
                .scannedFiles(items.size())
                .createdAccounts(created)
                .updatedAccounts(updated)
                .skippedFiles(skipped)
                .enteredPoolCount(poolEnterResult.getEnteredCount())
                .alreadyInPoolCount(poolEnterResult.getAlreadyInPoolCount())
                .importedAccountIds(new ArrayList<>(importedAccountIds))
                .build();
    }

    public ProxyPoolTokenImportResultDTO scan(Long merchantUserId) {
        return confirm(merchantUserId, null);
    }

    private ProxyPoolTokenImportPreviewDTO buildPreview(DirectoryContext directoryContext, List<ImportPreviewItem> items) {
        int importableFiles = 0;
        int creatableAccounts = 0;
        int updatableAccounts = 0;
        int skippedFiles = 0;

        for (ImportPreviewItem item : items) {
            if (item == null || !item.isImportable()) {
                skippedFiles++;
                continue;
            }
            importableFiles++;
            if ("CREATE".equals(item.getAction())) {
                creatableAccounts++;
            } else if ("UPDATE".equals(item.getAction())) {
                updatableAccounts++;
            }
        }

        return ProxyPoolTokenImportPreviewDTO.builder()
                .configured(true)
                .rootDirectoryExists(directoryContext.isRootDirectoryExists())
                .merchantDirectoryExists(true)
                .merchantDirectory(directoryContext.getMerchantDir().toString())
                .scannedFiles(items.size())
                .importableFiles(importableFiles)
                .creatableAccounts(creatableAccounts)
                .updatableAccounts(updatableAccounts)
                .skippedFiles(skippedFiles)
                .items(items.stream().map(ImportPreviewItem::toDto).toList())
                .build();
    }

    private ProxyPoolTokenImportPreviewDTO emptyPreview(boolean configured,
                                                        boolean rootExists,
                                                        Path merchantDir,
                                                        boolean merchantExists) {
        return ProxyPoolTokenImportPreviewDTO.builder()
                .configured(configured)
                .rootDirectoryExists(rootExists)
                .merchantDirectoryExists(merchantExists)
                .merchantDirectory(merchantDir != null ? merchantDir.toString() : null)
                .scannedFiles(0)
                .importableFiles(0)
                .creatableAccounts(0)
                .updatableAccounts(0)
                .skippedFiles(0)
                .items(List.of())
                .build();
    }

    private ProxyPoolTokenImportResultDTO emptyResult(boolean configured,
                                                      boolean rootExists,
                                                      Path merchantDir,
                                                      boolean merchantExists) {
        return ProxyPoolTokenImportResultDTO.builder()
                .configured(configured)
                .rootDirectoryExists(rootExists)
                .merchantDirectoryExists(merchantExists)
                .merchantDirectory(merchantDir != null ? merchantDir.toString() : null)
                .scannedFiles(0)
                .createdAccounts(0)
                .updatedAccounts(0)
                .skippedFiles(0)
                .enteredPoolCount(0)
                .alreadyInPoolCount(0)
                .importedAccountIds(List.of())
                .build();
    }

    private AccountPoolEnterResultDTO emptyPoolResult() {
        return AccountPoolEnterResultDTO.builder()
                .requestedCount(0)
                .enteredCount(0)
                .alreadyInPoolCount(0)
                .skippedCount(0)
                .pooledAccountIds(List.of())
                .build();
    }

    private List<ImportPreviewItem> analyzeFiles(Long merchantUserId,
                                                 DirectoryContext directoryContext,
                                                 List<String> relativePaths) {
        if (directoryContext == null || directoryContext.getMerchantDir() == null) {
            return List.of();
        }

        List<ImportPreviewItem> items = new ArrayList<>();
        if (relativePaths == null || relativePaths.isEmpty()) {
            for (Path file : listJsonFiles(directoryContext.getMerchantDir())) {
                items.add(analyzeExistingFile(merchantUserId, directoryContext.getMerchantDir(), file));
            }
            return items;
        }

        Set<String> uniquePaths = new LinkedHashSet<>();
        for (String relativePath : relativePaths) {
            String normalized = normalizeRelativePath(relativePath);
            if (!StringUtils.hasText(normalized) || !uniquePaths.add(normalized)) {
                continue;
            }
            items.add(analyzeRequestedFile(merchantUserId, directoryContext.getMerchantDir(), normalized));
        }
        return items;
    }

    private List<Path> listJsonFiles(Path merchantDir) {
        try (Stream<Path> stream = Files.walk(merchantDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            throw new IllegalStateException("读取 token 导入目录失败");
        }
    }

    private ImportPreviewItem analyzeExistingFile(Long merchantUserId, Path merchantDir, Path file) {
        String relativePath = merchantDir.relativize(file).toString().replace('\\', '/');
        return analyzeReadableFile(merchantUserId, file, relativePath);
    }

    private ImportPreviewItem analyzeRequestedFile(Long merchantUserId, Path merchantDir, String relativePath) {
        Path resolved;
        try {
            resolved = merchantDir.resolve(relativePath).normalize();
        } catch (InvalidPathException ex) {
            return skippedPreview(relativePath, relativePath, "路径非法");
        }
        if (!resolved.startsWith(merchantDir)) {
            return skippedPreview(relativePath, relativePath, "路径越界，已拒绝导入");
        }
        if (!Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            return skippedPreview(relativePath, relativePath, "文件不存在");
        }
        if (!resolved.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
            return skippedPreview(relativePath, resolved.getFileName().toString(), "仅支持导入 .json 文件");
        }
        return analyzeReadableFile(merchantUserId, resolved, relativePath);
    }

    private ImportPreviewItem analyzeReadableFile(Long merchantUserId, Path file, String relativePath) {
        String fileName = file != null && file.getFileName() != null ? file.getFileName().toString() : relativePath;
        try {
            String tokenJson = Files.readString(file);
            if (!StringUtils.hasText(tokenJson)) {
                return skippedPreview(relativePath, fileName, "文件内容为空");
            }

            JsonNode root = objectMapper.readTree(tokenJson);
            if (root == null || !root.isObject() || !looksLikeTokenJson(root)) {
                return skippedPreview(relativePath, fileName, "不是可识别的 token.json");
            }

            String email = resolveEmail(root);
            if (!StringUtils.hasText(email)) {
                return skippedPreview(relativePath, fileName, "无法识别邮箱");
            }

            UserAccount existingAccount = userAccountService.getAccountByEmail(merchantUserId, email);
            return ImportPreviewItem.builder()
                    .relativePath(relativePath)
                    .fileName(fileName)
                    .importable(true)
                    .action(existingAccount == null ? "CREATE" : "UPDATE")
                    .email(email)
                    .existingAccountId(existingAccount != null ? existingAccount.getId() : null)
                    .currentPoolState(existingAccount != null ? existingAccount.getPoolState() : null)
                    .alreadyInPool(existingAccount != null && "ACTIVE".equalsIgnoreCase(existingAccount.getPoolState()))
                    .tokenFamily(userAccountService.normalizeTokenFamily(userAccountService.parseTokenFamily(tokenJson)))
                    .planType(userAccountService.normalizePlanType(userAccountService.parsePlanType(tokenJson)))
                    .expiresAt(userAccountService.parseExpiredAt(tokenJson))
                    .tokenJson(tokenJson)
                    .build();
        } catch (Exception ex) {
            return skippedPreview(relativePath, fileName, "读取或解析失败");
        }
    }

    private boolean looksLikeTokenJson(JsonNode root) {
        return hasText(root, "access_token")
                || hasText(root, "refresh_token")
                || hasText(root, "id_token")
                || hasText(root, "account_id");
    }

    private String resolveEmail(JsonNode root) {
        String email = firstText(root, "email", "user_email", "login_email");
        if (!StringUtils.hasText(email) && root.has("user") && root.get("user").isObject()) {
            email = firstText(root.get("user"), "email");
        }
        if (!StringUtils.hasText(email)) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String firstText(JsonNode root, String... fieldNames) {
        if (root == null || fieldNames == null) {
            return null;
        }
        for (String fieldName : fieldNames) {
            if (hasText(root, fieldName)) {
                return root.get(fieldName).asText();
            }
        }
        return null;
    }

    private boolean hasText(JsonNode root, String fieldName) {
        return root != null
                && StringUtils.hasText(fieldName)
                && root.has(fieldName)
                && !root.get(fieldName).isNull()
                && StringUtils.hasText(root.get(fieldName).asText());
    }

    private String normalizeRelativePath(String relativePath) {
        if (!StringUtils.hasText(relativePath)) {
            return null;
        }
        String sanitized = relativePath.trim().replace('\\', '/');
        if (sanitized.startsWith("/")) {
            return null;
        }
        try {
            Path normalizedPath = Paths.get(sanitized).normalize();
            String normalized = normalizedPath.toString().replace('\\', '/');
            if (!StringUtils.hasText(normalized) || normalized.startsWith("..")) {
                return null;
            }
            return normalized;
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    private ImportPreviewItem skippedPreview(String relativePath, String fileName, String reason) {
        return ImportPreviewItem.builder()
                .relativePath(relativePath)
                .fileName(fileName)
                .importable(false)
                .action("SKIP")
                .reason(reason)
                .build();
    }

    private DirectoryContext resolveDirectoryContext(Long merchantUserId) {
        Path rootDir = resolveRootDir(false);
        boolean configured = rootDir != null;
        boolean rootExists = configured && Files.isDirectory(rootDir);
        Path merchantDir = configured && merchantUserId != null
                ? rootDir.resolve(String.valueOf(merchantUserId)).normalize()
                : null;
        boolean merchantExists = merchantDir != null && Files.isDirectory(merchantDir);
        return DirectoryContext.of(configured, rootDir, rootExists, merchantDir, merchantExists);
    }

    private Path resolveRootDir(boolean required) {
        String configured = properties.getTokenImportDir();
        if (!StringUtils.hasText(configured)) {
            if (required) {
                throw new IllegalStateException("未配置 app.proxy.pool.token-import-dir");
            }
            return null;
        }
        try {
            return Paths.get(configured.trim()).toAbsolutePath().normalize();
        } catch (InvalidPathException ex) {
            throw new IllegalStateException("token 导入目录配置无效");
        }
    }

    @Data
    @AllArgsConstructor(staticName = "of")
    private static class DirectoryContext {
        private boolean configured;
        private Path rootDir;
        private boolean rootDirectoryExists;
        private Path merchantDir;
        private boolean merchantDirectoryExists;
    }

    @Data
    @Builder
    private static class ImportPreviewItem {
        private String relativePath;
        private String fileName;
        private boolean importable;
        private String action;
        private String email;
        private String reason;
        private Long existingAccountId;
        private String currentPoolState;
        private boolean alreadyInPool;
        private String tokenFamily;
        private String planType;
        private String expiresAt;
        private String tokenJson;

        private ProxyPoolTokenImportPreviewItemDTO toDto() {
            return ProxyPoolTokenImportPreviewItemDTO.builder()
                    .relativePath(relativePath)
                    .fileName(fileName)
                    .importable(importable)
                    .action(action)
                    .email(email)
                    .reason(reason)
                    .existingAccountId(existingAccountId)
                    .currentPoolState(currentPoolState)
                    .alreadyInPool(alreadyInPool)
                    .tokenFamily(tokenFamily)
                    .planType(planType)
                    .expiresAt(expiresAt)
                    .build();
        }
    }
}
