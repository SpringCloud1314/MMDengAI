package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.*;
import com.monquiet.autogpt.service.AuthService;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.TurnstileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final TurnstileService turnstileService;
    private final CurrentUserService currentUserService;

    @PostMapping("/send-code")
    public Result<AuthSendCodeResponse> sendCode(@Valid @RequestBody AuthSendCodeRequest request, HttpServletRequest httpRequest) {
        String debugCode = authService.sendCode(request.getEmail(), request.getPurpose(), httpRequest);
        return Result.ok(AuthSendCodeResponse.builder().debugCode(debugCode).build());
    }

    @PostMapping("/register")
    public Result<AuthResponse> register(@Valid @RequestBody AuthRegisterRequest request, HttpServletRequest httpRequest) {
        if (!turnstileService.verify(request.getTurnstileToken(), httpRequest)) {
            return Result.fail(400, "防机器人验证失败");
        }
        return Result.ok(authService.register(request, httpRequest));
    }

    @PostMapping("/login")
    public Result<AuthResponse> login(@Valid @RequestBody AuthLoginRequest request, HttpServletRequest httpRequest) {
        return Result.ok(authService.login(request, httpRequest));
    }

    @PostMapping("/linuxdo")
    public Result<AuthResponse> loginLinuxDo(@Valid @RequestBody AuthLinuxDoRequest request, HttpServletRequest httpRequest) {
        if (!turnstileService.verify(request.getTurnstileToken(), httpRequest)) {
            return Result.fail(400, "防机器人验证失败");
        }
        return Result.ok(authService.loginWithLinuxDo(request, httpRequest));
    }

    @GetMapping("/me")
    public Result<UserProfileDTO> me() {
        Long userId = currentUserService.getRequiredUserId();
        UserProfileDTO profile = authService.getProfile(userId);
        return Result.ok(profile);
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        String token = currentUserService.getTokenFromRequest(request);
        authService.logout(token);
        return Result.ok(null);
    }

    @GetMapping("/turnstile/site-key")
    public Result<TurnstileSiteKeyDTO> siteKey() {
        boolean enabled = turnstileService.isEnabled();
        return Result.ok(TurnstileSiteKeyDTO.builder()
                .enabled(enabled)
                .siteKey(enabled ? turnstileService.getSiteKey() : null)
                .build());
    }
}
