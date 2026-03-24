package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyPoolBindingDTO {
    private Long id;
    private Long proxyApiKeyId;
    private Long userAccountId;
    private Long accountTokenId;
    private String providerCode;
    private String bindingRole;
    private Integer priority;
    private String status;
    private Integer stickyWeight;
    private Integer failureCountWindow;
    private String assignedAt;
    private String unassignedAt;
    private String lastFailureAt;
    private String lastSuccessAt;
}
