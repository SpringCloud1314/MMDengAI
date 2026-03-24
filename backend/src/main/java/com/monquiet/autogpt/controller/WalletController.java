package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.dto.WalletRedeemRequest;
import com.monquiet.autogpt.dto.WalletSummaryDTO;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    @Autowired
    private WalletService walletService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/summary")
    public Result<WalletSummaryDTO> getSummary() {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(walletService.getSummary(userId));
    }

    @PostMapping("/redeem-key")
    public Result<WalletSummaryDTO> redeemKey(@Valid @RequestBody WalletRedeemRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        try {
            WalletSummaryDTO summary = walletService.redeemKey(userId, request.getKeyValue());
            return Result.ok("兑换成功，余额已到账", summary);
        } catch (RuntimeException ex) {
            int code = ex.getMessage() != null && ex.getMessage().contains("锁定") ? 423 : 400;
            return Result.fail(code, ex.getMessage());
        }
    }
}
