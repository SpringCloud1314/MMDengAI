package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AccountTokenFileImportResultDTO {
    private int uploadedFiles;
    private int createdAccounts;
    private int updatedAccounts;
    private int skippedFiles;
    private int enteredPoolCount;
    private int alreadyInPoolCount;
    private List<Long> importedAccountIds;
    private List<String> skippedFileNames;
}
