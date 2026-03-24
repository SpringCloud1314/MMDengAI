package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class ProxyPoolAssignRequest {

    @NotEmpty(message = "账号列表不能为空")
    private List<Long> userAccountIds;

    private String providerCode;
}
