package com.zosh.payload.dto;

import com.zosh.domain.UserRole;
import lombok.Data;

@Data
public class OAuthCallbackRequest {
    private String provider;
    private String code;
    private String redirectUri;
    private String idToken;
    private UserRole role;
}
