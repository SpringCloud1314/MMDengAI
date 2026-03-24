package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SyncTokenResponse {
    private Long accountId;
    private String providerAccountId;
    private String email;
    private String accessToken;
    private String expiresAt;
    private Boolean refreshed;
}
