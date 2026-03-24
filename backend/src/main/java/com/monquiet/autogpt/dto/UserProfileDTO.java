package com.monquiet.autogpt.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class UserProfileDTO {
    private Long id;
    private String username;
    private String email;
    private String avatarUrl;
    private String role;
    private String provider;
}
