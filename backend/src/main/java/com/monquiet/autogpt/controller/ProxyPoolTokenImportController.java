package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProxyPoolTokenImportConfigDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportConfirmRequest;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportPreviewDTO;
import com.monquiet.autogpt.dto.ProxyPoolTokenImportResultDTO;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.ProxyPoolTokenImportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/proxy-pool/token-import")
public class ProxyPoolTokenImportController {

    @Autowired
    private CurrentUserService currentUserService;

    @Autowired
    private ProxyPoolTokenImportService proxyPoolTokenImportService;

    @GetMapping("/config")
    public Result<ProxyPoolTokenImportConfigDTO> config() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        return Result.ok(proxyPoolTokenImportService.getConfig(merchantUserId));
    }

    @PostMapping("/preview")
    public Result<ProxyPoolTokenImportPreviewDTO> preview() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        return Result.ok("预扫描完成", proxyPoolTokenImportService.preview(merchantUserId));
    }

    @PostMapping("/confirm")
    public Result<ProxyPoolTokenImportResultDTO> confirm(@RequestBody(required = false) ProxyPoolTokenImportConfirmRequest request) {
        Long merchantUserId = currentUserService.getRequiredUserId();
        return Result.ok("确认导入完成", proxyPoolTokenImportService.confirm(
                merchantUserId,
                request != null ? request.getRelativePaths() : null
        ));
    }

    @PostMapping("/scan")
    public Result<ProxyPoolTokenImportResultDTO> scan() {
        Long merchantUserId = currentUserService.getRequiredUserId();
        return Result.ok("扫描并导入完成", proxyPoolTokenImportService.scan(merchantUserId));
    }
}
