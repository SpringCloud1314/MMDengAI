package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class OpenAiWebLoginStartResponse {
    private String state;
    private String authUrl;
    private String expiresAt;
}
