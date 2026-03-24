package com.monquiet.autogpt.service;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProviderExecutionResult {
    private int statusCode;
    private String rawBody;
    private String contentType;
    private JsonNode jsonBody;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private String providerModel;

    public boolean isSuccess() {
        return statusCode >= 200 && statusCode < 300;
    }
}
