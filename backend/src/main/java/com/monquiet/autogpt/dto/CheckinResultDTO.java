package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CheckinResultDTO {
    private boolean checkedIn;
    private int bonus;
    private Integer balance;
    private Integer maxCount;
    private Integer remainingCount;
}
