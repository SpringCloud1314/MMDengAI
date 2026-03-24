package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.PaymentCheckoutRequest;
import com.monquiet.autogpt.dto.PaymentCheckoutResponse;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.PaymentCheckoutService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentCheckoutController {

    @Autowired
    private PaymentCheckoutService paymentCheckoutService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/plus")
    public Result<PaymentCheckoutResponse> createPlus(@RequestBody(required = false) PaymentCheckoutRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(paymentCheckoutService.createPlusCheckout(userId, request));
    }

    @PostMapping("/team")
    public Result<PaymentCheckoutResponse> createTeam(@RequestBody(required = false) PaymentCheckoutRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(paymentCheckoutService.createTeamCheckout(userId, request));
    }
}
