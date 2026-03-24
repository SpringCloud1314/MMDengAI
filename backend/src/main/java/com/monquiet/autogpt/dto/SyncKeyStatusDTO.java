package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SyncKeyStatusDTO {
    private boolean enabled;
    private String lastUsedAt;
    private String lastUsedIp;
    private String lastUsedUa;
}
