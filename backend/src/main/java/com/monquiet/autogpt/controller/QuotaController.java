package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.entity.UserQuota;
import com.monquiet.autogpt.service.CurrentUserService;
import com.monquiet.autogpt.service.QuotaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/quota")
public class QuotaController {

    @Autowired
    private QuotaService quotaService;

    @Autowired
    private CurrentUserService currentUserService;

    @GetMapping("/current")
    public Result<UserQuota> getCurrentQuota() {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(quotaService.getTodayQuota(userId));
    }
}
