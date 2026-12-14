package com.zosh.payload.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OAuthUserProfile {
    private String provider;
    private String providerId;
    private String email;
    private String fullName;
    private String username;
    private String avatarUrl;
}
