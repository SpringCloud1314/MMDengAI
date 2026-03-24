package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.AdminDefaultMailPoolConfigDTO;
import com.monquiet.autogpt.dto.AdminDefaultMailPoolConfigSaveRequest;
import com.monquiet.autogpt.dto.AdminDefaultMailPoolConfigStatusRequest;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.exception.ForbiddenException;
import com.monquiet.autogpt.service.AuthService;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.DefaultMailPoolConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/default-mail-configs")
@RequiredArgsConstructor
public class AdminDefaultMailPoolConfigController {

    private final DefaultMailPoolConfigService defaultMailPoolConfigService;
    private final CurrentUserService currentUserService;
    private final AuthService authService;

    private Long requireAdmin() {
        Long userId = currentUserService.getRequiredUserId();
        if (!authService.isAdmin(userId)) {
            throw new ForbiddenException("无权限");
        }
        return userId;
    }

    @GetMapping
    public Result<List<AdminDefaultMailPoolConfigDTO>> list() {
        requireAdmin();
        return Result.ok(defaultMailPoolConfigService.listAll());
    }

    @PostMapping
    public Result<AdminDefaultMailPoolConfigDTO> create(@Valid @RequestBody AdminDefaultMailPoolConfigSaveRequest request) {
        Long userId = requireAdmin();
        return Result.ok(defaultMailPoolConfigService.create(userId, request));
    }

    @PutMapping("/{id}")
    public Result<AdminDefaultMailPoolConfigDTO> update(@PathVariable Long id,
                                                        @Valid @RequestBody AdminDefaultMailPoolConfigSaveRequest request) {
        Long userId = requireAdmin();
        return Result.ok(defaultMailPoolConfigService.update(id, userId, request));
    }

    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody AdminDefaultMailPoolConfigStatusRequest request) {
        Long userId = requireAdmin();
        defaultMailPoolConfigService.updateStatus(id, userId, Boolean.TRUE.equals(request.getEnabled()));
        return Result.ok(null);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        requireAdmin();
        defaultMailPoolConfigService.delete(id);
        return Result.ok(null);
    }
}
