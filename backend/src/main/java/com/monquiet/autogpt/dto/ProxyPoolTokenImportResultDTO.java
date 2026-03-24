package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyPoolTokenImportResultDTO {
    private boolean configured;
    private boolean rootDirectoryExists;
    private boolean merchantDirectoryExists;
    private String merchantDirectory;
    private int scannedFiles;
    private int createdAccounts;
    private int updatedAccounts;
    private int skippedFiles;
    private int enteredPoolCount;
    private int alreadyInPoolCount;
    private List<Long> importedAccountIds;
}
