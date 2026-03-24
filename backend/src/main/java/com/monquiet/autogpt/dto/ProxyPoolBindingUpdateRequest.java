package com.monquiet.autogpt.dto;

import lombok.Data;

@Data
public class ProxyPoolBindingUpdateRequest {
    private String providerCode;
    private String bindingRole;
    private Integer priority;
    private Integer stickyWeight;
    private String status;
}
