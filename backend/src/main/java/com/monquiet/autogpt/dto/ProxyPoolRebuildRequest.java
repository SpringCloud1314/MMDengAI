package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyPoolRebuildRequest {
    @NotEmpty(message = "userAccountIds 不能为空")
    private List<Long> userAccountIds;
    private String providerCode;
    private String reason;
}
