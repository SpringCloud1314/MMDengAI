package com.monquiet.autogpt.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProxyPoolTokenImportConfigDTO {
    private boolean configured;
    private boolean rootDirectoryExists;
    private boolean merchantDirectoryExists;
    private String tokenImportDir;
    private String merchantDirectory;
    private String expectedLayout;
}
