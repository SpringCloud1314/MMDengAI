package com.monquiet.autogpt.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.monquiet.autogpt.dto.ActivationKeyDTO;
import com.monquiet.autogpt.dto.KeyGenerateRequest;
import com.monquiet.autogpt.dto.KeyStatsDTO;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.exception.ForbiddenException;
import com.monquiet.autogpt.service.ActivationKeyService;
import com.monquiet.autogpt.service.AuthService;
import com.monquiet.autogpt.service.CurrentUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理员 - Key 管理接口
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/keys")
@RequiredArgsConstructor
public class AdminKeyController {

    private final ActivationKeyService activationKeyService;
    private final CurrentUserService currentUserService;
    private final AuthService authService;

    private void requireAdmin() {
        Long userId = currentUserService.getRequiredUserId();
        if (!authService.isAdmin(userId)) {
            throw new ForbiddenException("无权限");
        }
    }

    /**
     * 批量生成 Key
     */
    @PostMapping("/generate")
    public Result<List<ActivationKeyDTO>> generateKeys(@Valid @RequestBody KeyGenerateRequest request) {
        requireAdmin();
        Long adminId = currentUserService.getRequiredUserId();
        List<ActivationKeyDTO> keys = activationKeyService.generateKeys(request, adminId);
        return Result.ok("成功生成 " + keys.size() + " 个 Key", keys);
    }

    /**
     * 分页查询 Key 列表
     */
    @GetMapping("/list")
    public Result<IPage<ActivationKeyDTO>> listKeys(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) Integer status) {
        requireAdmin();
        IPage<ActivationKeyDTO> page = activationKeyService.listKeys(pageNum, pageSize, status);
        return Result.ok(page);
    }

    /**
     * 废弃指定 Key
     */
    @PutMapping("/{id}/revoke")
    public Result<Void> revokeKey(@PathVariable Long id) {
        requireAdmin();
        boolean success = activationKeyService.revokeKey(id);
        if (success) {
            return Result.ok("Key 已废弃", null);
        }
        return Result.fail("废弃失败, Key 可能已被使用或已废弃");
    }

    /**
     * Key 统计概览
     */
    @GetMapping("/stats")
    public Result<KeyStatsDTO> getStats() {
        requireAdmin();
        return Result.ok(activationKeyService.getStats());
    }
}
