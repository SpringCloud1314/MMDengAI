package com.monquiet.autogpt.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class WalletRedeemRequest {

    @NotBlank(message = "Key 不能为空")
    private String keyValue;
}
