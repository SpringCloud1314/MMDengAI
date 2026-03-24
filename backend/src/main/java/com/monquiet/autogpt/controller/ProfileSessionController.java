package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.ProfileTeamEntryRequest;
import com.monquiet.autogpt.dto.ProfileSessionResponse;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.service.AccountProfileService;
import com.monquiet.autogpt.service.CurrentUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile-sessions")
public class ProfileSessionController {

    @Autowired
    private AccountProfileService accountProfileService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping("/{accountId}/prepare")
    public Result<ProfileSessionResponse> prepare(@PathVariable("accountId") Long accountId) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.prepareProfile(userId, accountId));
    }

    @GetMapping("/{accountId}/status")
    public Result<ProfileSessionResponse> status(@PathVariable("accountId") Long accountId) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.getProfileStatus(userId, accountId));
    }

    @PostMapping("/{accountId}/reset")
    public Result<ProfileSessionResponse> reset(@PathVariable("accountId") Long accountId) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.resetProfile(userId, accountId));
    }

    @PostMapping("/{accountId}/login-entry")
    public Result<ProfileSessionResponse> loginEntry(@PathVariable("accountId") Long accountId) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.createLoginEntry(userId, accountId));
    }

    @PostMapping("/{accountId}/mark-logged-in")
    public Result<ProfileSessionResponse> markLoggedIn(@PathVariable("accountId") Long accountId) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.markLoggedIn(userId, accountId));
    }

    @PostMapping("/{accountId}/team-entry")
    public Result<ProfileSessionResponse> teamEntry(@PathVariable("accountId") Long accountId,
                                                    @RequestBody(required = false) ProfileTeamEntryRequest request) {
        Long userId = currentUserService.getRequiredUserId();
        return Result.ok(accountProfileService.createTeamEntry(userId, accountId, request));
    }
}
