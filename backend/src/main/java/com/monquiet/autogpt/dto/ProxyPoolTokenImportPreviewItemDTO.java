package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyPoolTokenImportPreviewItemDTO {
    private String relativePath;
    private String fileName;
    private boolean importable;
    private String action;
    private String email;
    private String reason;
    private Long existingAccountId;
    private String currentPoolState;
    private boolean alreadyInPool;
    private String tokenFamily;
    private String planType;
    private String expiresAt;
}
