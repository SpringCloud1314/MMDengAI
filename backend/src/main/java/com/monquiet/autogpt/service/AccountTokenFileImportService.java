package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.monquiet.autogpt.dto.AccountPoolEnterResultDTO;
import com.monquiet.autogpt.dto.AccountTokenFileImportResultDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AccountTokenFileImportService {

    private static final String IMPORT_SOURCE = "upload-file";
    private static final String IMPORT_STATUS = "IMPORTED";
    private static final String IMPORT_PASSWORD = "IMPORTED_TOKEN_ONLY";

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountService userAccountService;

    public AccountTokenFileImportResultDTO importFiles(Long userId, List<MultipartFile> files) {
        if (userId == null) {
            throw new IllegalArgumentException("用户未登录");
        }
        if (CollectionUtils.isEmpty(files)) {
            throw new IllegalArgumentException("请至少上传一个 token.json 文件");
        }

        int created = 0;
        int updated = 0;
        int skipped = 0;
        Set<Long> importedAccountIds = new LinkedHashSet<>();
        List<String> skippedFileNames = new ArrayList<>();

        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            String displayName = resolveDisplayName(file, i);
            try {
                if (file == null || file.isEmpty()) {
                    skipped++;
                    skippedFileNames.add(displayName);
                    continue;
                }

                String tokenJson = new String(file.getBytes(), StandardCharsets.UTF_8);
                if (!StringUtils.hasText(tokenJson)) {
                    skipped++;
                    skippedFileNames.add(displayName);
                    continue;
                }

                JsonNode root = objectMapper.readTree(tokenJson);
                if (root == null || !root.isObject() || !looksLikeTokenJson(root)) {
                    skipped++;
                    skippedFileNames.add(displayName);
                    continue;
                }

                String email = resolveEmail(root);
                if (!StringUtils.hasText(email)) {
                    skipped++;
                    skippedFileNames.add(displayName);
                    continue;
                }

                boolean existed = userAccountService.getAccountByEmail(userId, email) != null;
                Long accountId = userAccountService.upsertImportedTokenAccount(
                        userId,
                        email,
                        IMPORT_PASSWORD,
                        tokenJson,
                        IMPORT_STATUS,
                        IMPORT_SOURCE
                );
                importedAccountIds.add(accountId);
                if (existed) {
                    updated++;
                } else {
                    created++;
                }
            } catch (Exception ex) {
                skipped++;
                skippedFileNames.add(displayName);
            }
        }

        int enteredPoolCount = 0;
        int alreadyInPoolCount = 0;
        if (!importedAccountIds.isEmpty()) {
            AccountPoolEnterResultDTO enterResult = userAccountService.enterAccountsToPool(
                    userId,
                    new ArrayList<>(importedAccountIds),
                    IMPORT_SOURCE
            );
            if (enterResult != null) {
                enteredPoolCount = enterResult.getEnteredCount();
                alreadyInPoolCount = enterResult.getAlreadyInPoolCount();
            }
        }

        return AccountTokenFileImportResultDTO.builder()
                .uploadedFiles(files.size())
                .createdAccounts(created)
                .updatedAccounts(updated)
                .skippedFiles(skipped)
                .enteredPoolCount(enteredPoolCount)
                .alreadyInPoolCount(alreadyInPoolCount)
                .importedAccountIds(new ArrayList<>(importedAccountIds))
                .skippedFileNames(skippedFileNames)
                .build();
    }

    private String resolveDisplayName(MultipartFile file, int index) {
        if (file != null && StringUtils.hasText(file.getOriginalFilename())) {
            return file.getOriginalFilename().trim();
        }
        return "token_" + (index + 1) + ".json";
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
}
