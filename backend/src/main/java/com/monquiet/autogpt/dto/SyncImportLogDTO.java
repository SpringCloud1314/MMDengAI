package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SyncImportLogDTO {
    private Long id;
    private int imported;
    private int skipped;
    private int conflicts;
    private String requestedEmails;
    private boolean importAll;
    private String createdAt;
}
