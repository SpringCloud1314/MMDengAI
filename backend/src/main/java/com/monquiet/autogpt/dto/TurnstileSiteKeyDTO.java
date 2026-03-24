package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TurnstileSiteKeyDTO {
    private boolean enabled;
    private String siteKey;
}
