package com.zosh.controller;


import com.zosh.payload.dto.LoginDTO;
import com.zosh.payload.dto.OAuthCallbackRequest;
import com.zosh.payload.dto.SignupDTO;
import com.zosh.payload.response.AuthResponse;
import com.zosh.service.AuthService;
import com.zosh.service.OAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@CrossOrigin(origins = {"https://salon-service-project.vercel.app", "http://localhost:5173", "http://localhost:3000", "http://localhost:5170"})
@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final OAuthService oauthService;

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(
            @RequestBody SignupDTO req
            ) throws Exception {
        AuthResponse res =authService.signup(req);
        return ResponseEntity.ok(res);

    }
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @RequestBody LoginDTO req
    ) throws Exception {
        AuthResponse res =authService.login(req.getEmail(),req.getPassword());
        return ResponseEntity.ok(res);

    }
    @GetMapping("/access-token/refresh-token/{refreshToken}")
    public ResponseEntity<AuthResponse> getAccessToken(
            @PathVariable String refreshToken
    ) throws Exception {



        AuthResponse res = authService.getAccessTokenFromRefreshToken(refreshToken);

        return ResponseEntity.ok(res);
    }

    @GetMapping("/oauth/providers")
    public ResponseEntity<Map<String, Object>> getOAuthProviders() {
        return ResponseEntity.ok(oauthService.getProviderStatuses());
    }

    @GetMapping("/oauth/{provider}/url")
    public ResponseEntity<Map<String, String>> getOAuthAuthorizationUrl(
            @PathVariable String provider,
            @RequestParam String redirectUri,
            @RequestParam(required = false, defaultValue = "") String state
    ) throws Exception {
        String url = oauthService.buildAuthorizationUrl(provider, redirectUri, state);
        return ResponseEntity.ok(Map.of("url", url, "provider", provider.toLowerCase()));
    }

    @PostMapping("/oauth/callback")
    public ResponseEntity<AuthResponse> handleOAuthCallback(
            @RequestBody OAuthCallbackRequest req
    ) throws Exception {
        AuthResponse res = authService.oauthLogin(req);
        return ResponseEntity.ok(res);
    }
}



