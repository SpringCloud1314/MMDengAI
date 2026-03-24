package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AccountPoolEnterResultDTO {
    private int requestedCount;
    private int enteredCount;
    private int alreadyInPoolCount;
    private int skippedCount;
    private List<Long> pooledAccountIds;
}
