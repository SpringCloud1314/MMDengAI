package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfileSessionResponse {
    private Long accountId;
    private String email;
    private String profileKey;
    private String profileStatus;
    private String profilePath;
    private LocalDateTime lastProfileUsedAt;
    private String loginUrl;
    private String launchMode;
    private Boolean launchSupported;
    private String checkoutUrl;
    private Boolean helperRequired;
    private String helperAction;
    private Map<String, Object> helperPayload;
    private String message;
}
