package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyGatewayUsageResult {
    private Long preConsumed;
    private Long actualConsumed;
    private Long refunded;
    private Long balanceAfter;
}
