package com.zosh.service.impl;

import com.zosh.domain.UserRole;
import com.zosh.model.User;
import com.zosh.payload.dto.KeycloakUserDTO;
import com.zosh.payload.dto.OAuthCallbackRequest;
import com.zosh.payload.dto.OAuthUserProfile;
import com.zosh.payload.dto.SignupDTO;
import com.zosh.payload.response.AuthResponse;
import com.zosh.payload.response.TokenResponse;
import com.zosh.repository.UserRepository;
import com.zosh.service.AppJwtService;
import com.zosh.service.AuthService;
import com.zosh.service.KeycloakService;
import com.zosh.service.OAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final KeycloakService keycloakService;
    private final OAuthService oauthService;
    private final AppJwtService appJwtService;

    @Override
    public AuthResponse login(String username, String password) throws Exception {

        User user = userRepository.findByEmail(username);
        if (user == null) {
            user = userRepository.findByUsername(username);
        }
        String usernameToUse = (user != null) ? user.getUsername() : username;

        try {
            TokenResponse tokenResponse = keycloakService.getAdminAccessToken(
                    usernameToUse,
                    password,
                    "password", null);

            AuthResponse authResponse = new AuthResponse();
            authResponse.setRefresh_token(tokenResponse.getRefreshToken());
            authResponse.setJwt(tokenResponse.getAccessToken());
            if (user != null && user.getRole() != null) {
                authResponse.setRole(user.getRole());
            }
            authResponse.setMessage("login Success");
            return authResponse;
        } catch (Exception kcEx) {
            if (user != null && password != null && password.equals(user.getPassword())) {
                return buildAppJwtResponse(user, "login Success");
            }
            throw kcEx;
        }
    }

    @Override
    public AuthResponse signup(SignupDTO req) throws Exception {
        if (userRepository.findByEmail(req.getEmail()) != null) {
            throw new Exception("Email is already registered");
        }
        if (userRepository.findByUsername(req.getUsername()) != null) {
            throw new Exception("Username is already taken");
        }

        boolean keycloakCreated = false;
        try {
            keycloakService.createUser(req);
            keycloakCreated = true;
        } catch (Exception ignored) {
            // Fallback gracefully to app-signed JWT when Keycloak admin API is unavailable/unauthorized
        }

        User user = new User();
        user.setUsername(req.getUsername());
        user.setPassword(req.getPassword());
        user.setEmail(req.getEmail());
        user.setRole(req.getRole() != null ? req.getRole() : UserRole.CUSTOMER);
        user.setFullName(req.getFullName());
        user.setAuthProvider("LOCAL");
        user.setCreatedAt(LocalDateTime.now());

        user = userRepository.save(user);

        if (keycloakCreated) {
            try {
                TokenResponse tokenResponse = keycloakService.getAdminAccessToken(
                        req.getUsername(),
                        req.getPassword(),
                        "password", null);

                AuthResponse authResponse = new AuthResponse();
                authResponse.setRefresh_token(tokenResponse.getRefreshToken());
                authResponse.setJwt(tokenResponse.getAccessToken());
                authResponse.setRole(user.getRole());
                authResponse.setMessage("Registered Successfully");
                return authResponse;
            } catch (Exception ignored) {
            }
        }

        return buildAppJwtResponse(user, "Registered Successfully");
    }

    @Override
    public AuthResponse getAccessTokenFromRefreshToken(String refreshToken) throws Exception {
        Map<String, Object> appClaims = appJwtService.parseAndValidate(refreshToken);
        if (appClaims != null && "REFRESH".equals(appClaims.get("tokenType"))) {
            User user = null;
            if (appClaims.get("email") != null) {
                user = userRepository.findByEmail(String.valueOf(appClaims.get("email")));
            }
            if (user == null && appClaims.get("sub") != null) {
                try {
                    user = userRepository.findById(Long.parseLong(String.valueOf(appClaims.get("sub")))).orElse(null);
                } catch (NumberFormatException ignored) {
                }
            }
            if (user != null) {
                return buildAppJwtResponse(user, "login Success");
            }
        }

        TokenResponse tokenResponse = keycloakService.getAdminAccessToken(
                null,
                null,
                "refresh_token", refreshToken);

        AuthResponse authResponse = new AuthResponse();
        authResponse.setRefresh_token(tokenResponse.getRefreshToken());
        authResponse.setJwt(tokenResponse.getAccessToken());
        authResponse.setMessage("login Success");
        return authResponse;
    }

    @Override
    public AuthResponse oauthLogin(OAuthCallbackRequest req) throws Exception {
        String provider = req.getProvider() != null ? req.getProvider().toLowerCase().trim() : "";

        // Optional Keycloak Identity Provider (kc_idp_hint) code exchange path
        if (!oauthService.isDirectConfigured(provider) && oauthService.isKeycloakIdpEnabled()
                && req.getIdToken() == null && req.getCode() != null) {
            TokenResponse tokenResponse = keycloakService.exchangeAuthorizationCode(req.getCode(), req.getRedirectUri());
            KeycloakUserDTO kcUser = keycloakService.fetchUserProfileByJwt("Bearer " + tokenResponse.getAccessToken());
            UserRole role = req.getRole() != null ? req.getRole() : UserRole.CUSTOMER;

            User user = kcUser.getEmail() != null ? userRepository.findByEmail(kcUser.getEmail()) : null;
            if (user == null && kcUser.getUsername() != null) {
                user = userRepository.findByUsername(kcUser.getUsername());
            }
            if (user == null) {
                user = new User();
                user.setEmail(kcUser.getEmail());
                user.setUsername(resolveUniqueUsername(kcUser.getUsername(), kcUser.getEmail()));
                String fullName = ((kcUser.getFirstName() != null ? kcUser.getFirstName() : "") + " "
                        + (kcUser.getLastName() != null ? kcUser.getLastName() : "")).trim();
                user.setFullName(fullName.isEmpty() ? user.getUsername() : fullName);
                user.setRole(role);
                user.setPassword(UUID.randomUUID() + "Aa1!");
                user.setAuthProvider(provider.toUpperCase());
                user = userRepository.save(user);
            }

            AuthResponse authResponse = new AuthResponse();
            authResponse.setJwt(tokenResponse.getAccessToken());
            authResponse.setRefresh_token(tokenResponse.getRefreshToken());
            authResponse.setRole(user.getRole());
            authResponse.setMessage("Authenticated with " + provider.toUpperCase());
            return authResponse;
        }

        OAuthUserProfile profile = oauthService.fetchUserProfile(req);
        User user = userRepository.findByEmail(profile.getEmail());

        if (user == null) {
            UserRole assignedRole = req.getRole() != null ? req.getRole() : UserRole.CUSTOMER;
            String uniqueUsername = resolveUniqueUsername(profile.getUsername(), profile.getEmail());
            String managedPassword = "OAuth#" + UUID.randomUUID().toString().replace("-", "");

            user = new User();
            user.setEmail(profile.getEmail());
            user.setFullName(profile.getFullName());
            user.setUsername(uniqueUsername);
            user.setPassword(managedPassword);
            user.setRole(assignedRole);
            user.setAuthProvider(profile.getProvider());
            user.setProviderId(profile.getProviderId());
            user.setAvatarUrl(profile.getAvatarUrl());
            user.setCreatedAt(LocalDateTime.now());
            user = userRepository.save(user);
        } else {
            boolean dirty = false;
            if (profile.getAvatarUrl() != null && !profile.getAvatarUrl().equals(user.getAvatarUrl())) {
                user.setAvatarUrl(profile.getAvatarUrl());
                dirty = true;
            }
            if (user.getAuthProvider() == null) {
                user.setAuthProvider(profile.getProvider());
                user.setProviderId(profile.getProviderId());
                dirty = true;
            }
            if (dirty) {
                user = userRepository.save(user);
            }
        }

        // Best-effort Keycloak sync & token issuance; fallback to signed AppJwtService token if Keycloak admin API returns 401/error
        try {
            SignupDTO syncDto = new SignupDTO();
            syncDto.setEmail(user.getEmail());
            syncDto.setFullName(user.getFullName());
            syncDto.setUsername(user.getUsername());
            syncDto.setPassword(user.getPassword());
            syncDto.setRole(user.getRole());

            String kcUsername = keycloakService.ensureSocialUser(syncDto);
            TokenResponse tokenResponse = keycloakService.getAdminAccessToken(
                    kcUsername,
                    user.getPassword(),
                    "password",
                    null
            );

            AuthResponse authResponse = new AuthResponse();
            authResponse.setRefresh_token(tokenResponse.getRefreshToken());
            authResponse.setJwt(tokenResponse.getAccessToken());
            authResponse.setRole(user.getRole());
            authResponse.setMessage("Authenticated with " + profile.getProvider());
            return authResponse;
        } catch (Exception ignored) {
            return buildAppJwtResponse(user, "Authenticated with " + profile.getProvider());
        }
    }

    private AuthResponse buildAppJwtResponse(User user, String message) throws Exception {
        AuthResponse authResponse = new AuthResponse();
        authResponse.setJwt(appJwtService.generateAccessToken(user));
        authResponse.setRefresh_token(appJwtService.generateRefreshToken(user));
        authResponse.setRole(user.getRole());
        authResponse.setMessage(message);
        return authResponse;
    }

    private String resolveUniqueUsername(String preferred, String email) {
        String base = (preferred != null && !preferred.isBlank())
                ? preferred
                : (email != null && email.contains("@") ? email.split("@")[0] : "user");
        base = base.toLowerCase().replaceAll("[^a-z0-9._-]", "");
        if (base.isBlank()) base = "user";

        if (userRepository.findByUsername(base) == null) {
            return base;
        }
        String candidate = base + "_" + Math.abs((email != null ? email : UUID.randomUUID().toString()).hashCode() % 10000);
        if (userRepository.findByUsername(candidate) == null) {
            return candidate;
        }
        return base + "_" + System.currentTimeMillis() % 100000;
    }
}
