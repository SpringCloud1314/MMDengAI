package com.monquiet.autogpt.controller;

import com.monquiet.autogpt.dto.CheckinResultDTO;
import com.monquiet.autogpt.dto.Result;
import com.monquiet.autogpt.service.CheckinService;
import com.monquiet.autogpt.service.CurrentUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/checkin")
public class CheckinController {

    @Autowired
    private CheckinService checkinService;

    @Autowired
    private CurrentUserService currentUserService;

    @PostMapping
    public Result<CheckinResultDTO> checkin() {
        Long userId = currentUserService.getRequiredUserId();
        CheckinResultDTO result = checkinService.checkin(userId);
        return Result.ok(result);
    }
}
