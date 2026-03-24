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
public class ProxyPoolTokenImportPreviewDTO {
    private boolean configured;
    private boolean rootDirectoryExists;
    private boolean merchantDirectoryExists;
    private String merchantDirectory;
    private int scannedFiles;
    private int importableFiles;
    private int creatableAccounts;
    private int updatableAccounts;
    private int skippedFiles;
    private List<ProxyPoolTokenImportPreviewItemDTO> items;
}
