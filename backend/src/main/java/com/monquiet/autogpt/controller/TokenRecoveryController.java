package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.TokenRecoveryRequest;
import com.monquiet.autogpt.dto.TokenRecoveryResponse;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.TokenRecoveryService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/openai")
public class TokenRecoveryController {

    @Autowired
    private TokenRecoveryService tokenRecoveryService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/token-recover")
    public Result<TokenRecoveryResponse> recover(@Valid @RequestBody TokenRecoveryRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(tokenRecoveryService.recoverToken(userId, request));
    }
}
