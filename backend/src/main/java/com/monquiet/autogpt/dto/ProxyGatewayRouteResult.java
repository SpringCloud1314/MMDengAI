package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyGatewayRouteResult {
    private Long proxyApiKeyId;
    private Long merchantUserId;
    private Long bindingId;
    private Long userAccountId;
    private Long accountTokenId;
    private String providerCode;
    private String bindingRole;
}
