package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.OpenAiWebLoginStartResponse;
import com.monquiet.autogpt.dto.OpenAiWebLoginStatusResponse;
import com.monquiet.autogpt.dto.OpenAiWebLoginSubmitRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.OpenAiWebLoginService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/openai/web-login")
public class OpenAiWebLoginController {

    @Autowired
    private OpenAiWebLoginService openAiWebLoginService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/start")
    public Result<OpenAiWebLoginStartResponse> start() {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(openAiWebLoginService.start(userId));
    }

    @PostMapping("/submit")
    public Result<OpenAiWebLoginStatusResponse> submit(@Valid @RequestBody OpenAiWebLoginSubmitRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(openAiWebLoginService.submitCallbackUrl(userId, request.getState(), request.getRedirectUrl()));
    }

    @GetMapping("/status/{state}")
    public Result<OpenAiWebLoginStatusResponse> status(@PathVariable("state") String state) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(openAiWebLoginService.getStatus(userId, state));
    }

    @GetMapping(value = "/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> callback(@RequestParam(value = "state", required = false) String state,
                                           @RequestParam(value = "code", required = false) String code,
                                           @RequestParam(value = "error", required = false) String error,
                                           @RequestParam(value = "error_description", required = false) String errorDescription) {
        String html = openAiWebLoginService.handleCallback(state, code, error, errorDescription);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .body(html);
    }
}
