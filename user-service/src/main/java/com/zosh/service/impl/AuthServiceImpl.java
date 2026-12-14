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
import com.zosh.service.AuthService;
import com.zosh.service.KeycloakService;
import com.zosh.service.OAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final KeycloakService keycloakService;
    private final OAuthService oauthService;

    @Override
    public AuthResponse login(String username, String password) throws Exception {

        User user = userRepository.findByEmail(username);
        String usernameToUse = (user != null) ? user.getUsername() : username;

        TokenResponse tokenResponse=keycloakService.getAdminAccessToken(
                usernameToUse,
                password,
                "password",null);

        AuthResponse authResponse=new AuthResponse();
        authResponse.setRefresh_token(tokenResponse.getRefreshToken());
        authResponse.setJwt(tokenResponse.getAccessToken());
        if (user != null && user.getRole() != null) {
            authResponse.setRole(user.getRole());
        }
        authResponse.setMessage("login Success");
        return authResponse;
    }

    @Override
    public AuthResponse signup(SignupDTO req) throws Exception {
        keycloakService.createUser(req);

        User user = new User();
        user.setUsername(req.getUsername());
        user.setPassword(req.getPassword());
        user.setEmail(req.getEmail());
        user.setRole(req.getRole());
        user.setFullName(req.getFullName());
        user.setAuthProvider("LOCAL");
        user.setCreatedAt(LocalDateTime.now());

        userRepository.save(user);

        TokenResponse tokenResponse=keycloakService.getAdminAccessToken(req.getUsername(),
                req.getPassword(),
                "password",null);

        AuthResponse authResponse=new AuthResponse();
        authResponse.setRefresh_token(tokenResponse.getRefreshToken());
        authResponse.setJwt(tokenResponse.getAccessToken());
        authResponse.setRole(user.getRole());
        authResponse.setMessage("Registered Successfully");

        return authResponse;
    }

    @Override
    public AuthResponse getAccessTokenFromRefreshToken(String refreshToken) throws Exception {

        TokenResponse tokenResponse=keycloakService.getAdminAccessToken(
                null,
                null,
                "refresh_token",refreshToken);

        AuthResponse authResponse=new AuthResponse();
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

            SignupDTO signupDTO = new SignupDTO();
            signupDTO.setEmail(profile.getEmail());
            signupDTO.setFullName(profile.getFullName());
            signupDTO.setUsername(uniqueUsername);
            signupDTO.setPassword(managedPassword);
            signupDTO.setRole(assignedRole);

            String kcUsername = keycloakService.ensureSocialUser(signupDTO);

            user = new User();
            user.setEmail(profile.getEmail());
            user.setFullName(profile.getFullName());
            user.setUsername(kcUsername);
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

            SignupDTO syncDto = new SignupDTO();
            syncDto.setEmail(user.getEmail());
            syncDto.setFullName(user.getFullName());
            syncDto.setUsername(user.getUsername());
            syncDto.setPassword(user.getPassword());
            syncDto.setRole(user.getRole());
            keycloakService.ensureSocialUser(syncDto);
        }

        TokenResponse tokenResponse;
        try {
            tokenResponse = keycloakService.getAdminAccessToken(
                    user.getUsername(),
                    user.getPassword(),
                    "password",
                    null
            );
        } catch (Exception ex) {
            // If Keycloak user existed with a stale/different password, synchronize password cleanly
            String adminToken = keycloakService.getAdminAccessToken("admin", "Govind@123", "password", null).getAccessToken();
            KeycloakUserDTO kcUser = keycloakService.fetchFirstUserByEmail(user.getEmail(), adminToken);
            if (kcUser == null) {
                kcUser = keycloakService.fetchFirstUserByUsername(user.getUsername(), adminToken);
            }
            String freshPassword = "OAuth#" + UUID.randomUUID().toString().replace("-", "");
            keycloakService.resetUserPassword(kcUser.getId(), freshPassword, adminToken);
            user.setPassword(freshPassword);
            userRepository.save(user);
            tokenResponse = keycloakService.getAdminAccessToken(user.getUsername(), freshPassword, "password", null);
        }

        AuthResponse authResponse = new AuthResponse();
        authResponse.setRefresh_token(tokenResponse.getRefreshToken());
        authResponse.setJwt(tokenResponse.getAccessToken());
        authResponse.setRole(user.getRole());
        authResponse.setMessage("Authenticated with " + profile.getProvider());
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
