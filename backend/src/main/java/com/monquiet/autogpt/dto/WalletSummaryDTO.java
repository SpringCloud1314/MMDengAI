package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class WalletSummaryDTO {
    private Integer balance;
    private Boolean checkedInToday;
    private Integer executionCost;
    private Integer keyRedeemValue;
}
