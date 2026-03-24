package com.monquiet.autogpt.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AdminDefaultMailPoolConfigDTO {
    private Long id;
    private String name;
    private String mailDomain;
    private String cfMailApiBase;
    private String adminPassword;
    private String jwtToken;
    private Integer weight;
    private Integer sortOrder;
    private Boolean enabled;
    private String remark;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
