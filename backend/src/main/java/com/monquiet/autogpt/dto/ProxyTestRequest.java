package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ProxyTestRequest {

    @NotBlank(message = "请先填写代理地址")
    private String proxyUrl;
}
