package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class ProxyPoolBindingCreateRequest {
    @NotEmpty(message = "请选择至少一个账号")
    private List<Long> userAccountIds;
    private String providerCode;
}
