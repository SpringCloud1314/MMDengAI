package com.monquiet.autogpt.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.monquiet.autogpt.dto.AccountHistoryDTO;
import com.monquiet.autogpt.dto.AccountPoolEnterRequest;
import com.monquiet.autogpt.dto.AccountPoolEnterResultDTO;
import com.monquiet.autogpt.dto.AccountTokenFileImportResultDTO;
import com.monquiet.autogpt.dto.BulkTokenDownloadRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.TokenRefreshRequest;
import com.monquiet.autogpt.dto.TokenRefreshResultDTO;
import com.monquiet.autogpt.entity.UserAccount;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.AccountTokenFileImportService;
import com.monquiet.autogpt.service.TokenRefreshService;
import com.monquiet.autogpt.service.TokenDownloadLogService;
import com.monquiet.autogpt.service.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    @Autowired
    private UserAccountService userAccountService;

    @Autowired
    private CurrentUserService currentUserService;

    @Autowired
    private TokenDownloadLogService tokenDownloadLogService;

    @Autowired
    private TokenRefreshService tokenRefreshService;

    @Autowired
    private AccountTokenFileImportService accountTokenFileImportService;

    @GetMapping("/history")
    public Result<IPage<AccountHistoryDTO>> history(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "5") int pageSize) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(userAccountService.listHistoryPage(userId, pageNum, pageSize));
    }

    @GetMapping("/valid")
    public Result<IPage<AccountHistoryDTO>> validHistory(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "5") int pageSize) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(userAccountService.listValidHistoryPage(userId, pageNum, pageSize));
    }

    @GetMapping("/pool")
    public Result<IPage<AccountHistoryDTO>> pooledHistory(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "100") int pageSize) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(userAccountService.listPooledHistoryPage(userId, pageNum, pageSize));
    }

    @PostMapping("/pool/enter")
    public Result<AccountPoolEnterResultDTO> enterPool(@Valid @RequestBody AccountPoolEnterRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        AccountPoolEnterResultDTO result = userAccountService.enterAccountsToPool(userId, request.getAccountIds(), "manual");
        return Result.ok("账号已处理入池", result);
    }

    @PostMapping(value = "/pool/import-files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<AccountTokenFileImportResultDTO> importTokenFiles(@RequestParam("files") List<MultipartFile> files) {
        Long userId = currentUserService.getRequiredUserId();
        AccountTokenFileImportResultDTO result = accountTokenFileImportService.importFiles(userId, files);
        return Result.ok("文件导入并进池完成", result);
    }

    @GetMapping("/{id}/token")
    public ResponseEntity<byte[]> downloadToken(@PathVariable("id") Long id, HttpServletRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        String tokenJson = userAccountService.getTokenJson(userId, id);
        UserAccount account = userAccountService.getAccount(userId, id);
        if (tokenJson == null || account == null) {
            return ResponseEntity.notFound().build();
        }

        tokenDownloadLogService.logDownload(userId, account, request);

        String fileName = buildTokenFileName(account);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(tokenJson.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/tokens/bulk")
    public ResponseEntity<byte[]> downloadBulkToken(@RequestBody @Valid BulkTokenDownloadRequest request,
                                                    HttpServletRequest servletRequest) {
        Long userId = currentUserService.getRequiredUserId();
        List<UserAccount> accounts = userAccountService.listAccountsByIds(userId, request.getAccountIds()).stream()
                .filter(account -> account.getTokenJsonEnc() != null)
                .sorted(Comparator.comparing(UserAccount::getId))
                .toList();

        if (accounts.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             ZipOutputStream zipOutputStream = new ZipOutputStream(outputStream, StandardCharsets.UTF_8)) {
            for (UserAccount account : accounts) {
                String tokenJson = userAccountService.getTokenJson(userId, account.getId());
                if (tokenJson == null) {
                    continue;
                }
                tokenDownloadLogService.logDownload(userId, account, servletRequest);
                ZipEntry entry = new ZipEntry(buildTokenFileName(account));
                zipOutputStream.putNextEntry(entry);
                zipOutputStream.write(tokenJson.getBytes(StandardCharsets.UTF_8));
                zipOutputStream.closeEntry();
            }
            zipOutputStream.finish();

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"));
            String zipName = "tokens_" + timestamp + ".zip";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + zipName + "\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(outputStream.toByteArray());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @PostMapping("/{id}/refresh")
    public Result<TokenRefreshResultDTO> refreshToken(@PathVariable("id") Long id,
                                                      @Valid @org.springframework.web.bind.annotation.RequestBody TokenRefreshRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        TokenRefreshResultDTO result = tokenRefreshService.refreshToken(userId, id, request.getIdempotentToken());
        return Result.ok("续期成功", result);
    }

    private String buildTokenFileName(UserAccount account) {
        String safeEmail = account.getEmail() != null
                ? account.getEmail().replaceAll("[^A-Za-z0-9]", "_")
                : "account";
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"));
        String baseName = safeEmail + "_" + timestamp;
        String tokenJson = userAccountService.getTokenJson(account.getUserId(), account.getId());
        String tokenFamily = userAccountService.parseTokenFamily(tokenJson);

        if ("codex".equalsIgnoreCase(tokenFamily)) {
            String planType = userAccountService.parseCodexPlanType(tokenJson);
            String normalizedPlan = userAccountService.normalizePlanTypeForFilename(planType);
            if (!normalizedPlan.isEmpty()) {
                return "cx-" + baseName + "-" + normalizedPlan + ".json";
            }
            return "cx-" + baseName + ".json";
        }

        String suffix = "free".equalsIgnoreCase(tokenFamily) ? "-free" : "";
        return baseName + suffix + ".json";
    }
}
