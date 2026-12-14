package com.zosh.service;

import com.zosh.payload.dto.OAuthCallbackRequest;
import com.zosh.payload.dto.OAuthUserProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OAuthService {

    private final RestTemplate restTemplate;
    private final KeycloakService keycloakService;

    @Value("${oauth.keycloak-idp-enabled:false}")
    private boolean keycloakIdpEnabled;

    @Value("${oauth.google.client-id:}")
    private String googleClientId;

    @Value("${oauth.google.client-secret:}")
    private String googleClientSecret;

    @Value("${oauth.github.client-id:}")
    private String githubClientId;

    @Value("${oauth.github.client-secret:}")
    private String githubClientSecret;

    @Value("${oauth.linkedin.client-id:}")
    private String linkedinClientId;

    @Value("${oauth.linkedin.client-secret:}")
    private String linkedinClientSecret;

    public Map<String, Object> getProviderStatuses() {
        Map<String, Object> providers = new HashMap<>();
        providers.put("google", Map.of(
                "enabled", isDirectConfigured("google") || keycloakIdpEnabled,
                "clientId", isNotBlank(googleClientId) ? googleClientId : "",
                "mode", isDirectConfigured("google") ? "direct" : (keycloakIdpEnabled ? "keycloak" : "unconfigured")
        ));
        providers.put("github", Map.of(
                "enabled", isDirectConfigured("github") || keycloakIdpEnabled,
                "clientId", isNotBlank(githubClientId) ? githubClientId : "",
                "mode", isDirectConfigured("github") ? "direct" : (keycloakIdpEnabled ? "keycloak" : "unconfigured")
        ));
        providers.put("linkedin", Map.of(
                "enabled", isDirectConfigured("linkedin") || keycloakIdpEnabled,
                "clientId", isNotBlank(linkedinClientId) ? linkedinClientId : "",
                "mode", isDirectConfigured("linkedin") ? "direct" : (keycloakIdpEnabled ? "keycloak" : "unconfigured")
        ));
        return providers;
    }

    public boolean isDirectConfigured(String provider) {
        return switch (provider.toLowerCase()) {
            case "google" -> isNotBlank(googleClientId) && isNotBlank(googleClientSecret);
            case "github" -> isNotBlank(githubClientId) && isNotBlank(githubClientSecret);
            case "linkedin" -> isNotBlank(linkedinClientId) && isNotBlank(linkedinClientSecret);
            default -> false;
        };
    }

    public boolean isKeycloakIdpEnabled() {
        return keycloakIdpEnabled;
    }

    public String buildAuthorizationUrl(String provider, String redirectUri, String state) throws Exception {
        String p = provider.toLowerCase();
        String encRedirect = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
        String encState = URLEncoder.encode(state != null ? state : "", StandardCharsets.UTF_8);

        if (isDirectConfigured(p)) {
            return switch (p) {
                case "google" -> "https://accounts.google.com/o/oauth2/v2/auth"
                        + "?client_id=" + URLEncoder.encode(googleClientId, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + encRedirect
                        + "&response_type=code"
                        + "&scope=" + URLEncoder.encode("openid email profile", StandardCharsets.UTF_8)
                        + "&access_type=offline"
                        + "&prompt=select_account"
                        + "&state=" + encState;
                case "github" -> "https://github.com/login/oauth/authorize"
                        + "?client_id=" + URLEncoder.encode(githubClientId, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + encRedirect
                        + "&scope=" + URLEncoder.encode("read:user user:email", StandardCharsets.UTF_8)
                        + "&state=" + encState;
                case "linkedin" -> "https://www.linkedin.com/oauth/v2/authorization"
                        + "?response_type=code"
                        + "&client_id=" + URLEncoder.encode(linkedinClientId, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + encRedirect
                        + "&scope=" + URLEncoder.encode("openid profile email", StandardCharsets.UTF_8)
                        + "&state=" + encState;
                default -> throw new IllegalArgumentException("Unsupported OAuth provider: " + provider);
            };
        }

        if (keycloakIdpEnabled) {
            return keycloakService.getKeycloakIdpAuthorizationUrl(p, redirectUri, state);
        }

        String envPrefix = p.toUpperCase();
        throw new IllegalStateException(
                capitalize(p) + " OAuth is not configured on user-service yet. Set "
                        + envPrefix + "_CLIENT_ID and " + envPrefix + "_CLIENT_SECRET in Render environment variables."
        );
    }

    public OAuthUserProfile fetchUserProfile(OAuthCallbackRequest req) throws Exception {
        String provider = req.getProvider() != null ? req.getProvider().toLowerCase().trim() : "";

        if ("google".equals(provider) && isNotBlank(req.getIdToken())) {
            return verifyGoogleIdToken(req.getIdToken());
        }

        if (!isNotBlank(req.getCode())) {
            throw new IllegalArgumentException("Authorization code is required");
        }

        return switch (provider) {
            case "google" -> exchangeGoogleCode(req.getCode(), req.getRedirectUri());
            case "github" -> exchangeGithubCode(req.getCode(), req.getRedirectUri());
            case "linkedin" -> exchangeLinkedinCode(req.getCode(), req.getRedirectUri());
            default -> throw new IllegalArgumentException("Unsupported OAuth provider: " + req.getProvider());
        };
    }

    private OAuthUserProfile verifyGoogleIdToken(String idToken) throws Exception {
        String url = "https://oauth2.googleapis.com/tokeninfo?id_token=" + URLEncoder.encode(idToken, StandardCharsets.UTF_8);
        ResponseEntity<Map<String, Object>> resp = restTemplate.exchange(
                url, HttpMethod.GET, null, new ParameterizedTypeReference<>() {}
        );
        Map<String, Object> body = resp.getBody();
        if (body == null || !isNotBlank(asString(body.get("email")))) {
            throw new Exception("Unable to verify Google ID token");
        }
        if (isNotBlank(googleClientId)) {
            String aud = asString(body.get("aud"));
            if (!googleClientId.equals(aud)) {
                throw new Exception("Google token audience mismatch");
            }
        }
        String email = asString(body.get("email"));
        String name = asString(body.get("name"));
        return OAuthUserProfile.builder()
                .provider("GOOGLE")
                .providerId(asString(body.get("sub")))
                .email(email)
                .fullName(isNotBlank(name) ? name : email.split("@")[0])
                .username(sanitizeUsername(email.split("@")[0]))
                .avatarUrl(asString(body.get("picture")))
                .build();
    }

    private OAuthUserProfile exchangeGoogleCode(String code, String redirectUri) throws Exception {
        if (!isDirectConfigured("google")) {
            throw new IllegalStateException("GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET are not configured.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("code", code);
        form.add("client_id", googleClientId);
        form.add("client_secret", googleClientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("grant_type", "authorization_code");

        ResponseEntity<Map<String, Object>> tokenResp = restTemplate.exchange(
                "https://oauth2.googleapis.com/token",
                HttpMethod.POST,
                new HttpEntity<>(form, headers),
                new ParameterizedTypeReference<>() {}
        );

        String accessToken = tokenResp.getBody() != null ? asString(tokenResp.getBody().get("access_token")) : null;
        if (!isNotBlank(accessToken)) {
            throw new Exception("Failed to obtain Google access token");
        }

        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setBearerAuth(accessToken);

        ResponseEntity<Map<String, Object>> userResp = restTemplate.exchange(
                "https://www.googleapis.com/oauth2/v3/userinfo",
                HttpMethod.GET,
                new HttpEntity<>(userHeaders),
                new ParameterizedTypeReference<>() {}
        );

        Map<String, Object> profile = userResp.getBody();
        if (profile == null || !isNotBlank(asString(profile.get("email")))) {
            throw new Exception("Google account did not return an email address");
        }

        String email = asString(profile.get("email"));
        String name = asString(profile.get("name"));
        return OAuthUserProfile.builder()
                .provider("GOOGLE")
                .providerId(asString(profile.get("sub")))
                .email(email)
                .fullName(isNotBlank(name) ? name : email.split("@")[0])
                .username(sanitizeUsername(email.split("@")[0]))
                .avatarUrl(asString(profile.get("picture")))
                .build();
    }

    private OAuthUserProfile exchangeGithubCode(String code, String redirectUri) throws Exception {
        if (!isDirectConfigured("github")) {
            throw new IllegalStateException("GITHUB_CLIENT_ID and GITHUB_CLIENT_SECRET are not configured.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", githubClientId);
        form.add("client_secret", githubClientSecret);
        form.add("code", code);
        if (isNotBlank(redirectUri)) {
            form.add("redirect_uri", redirectUri);
        }

        ResponseEntity<Map<String, Object>> tokenResp = restTemplate.exchange(
                "https://github.com/login/oauth/access_token",
                HttpMethod.POST,
                new HttpEntity<>(form, headers),
                new ParameterizedTypeReference<>() {}
        );

        String accessToken = tokenResp.getBody() != null ? asString(tokenResp.getBody().get("access_token")) : null;
        if (!isNotBlank(accessToken)) {
            String errDesc = tokenResp.getBody() != null ? asString(tokenResp.getBody().get("error_description")) : null;
            throw new Exception(isNotBlank(errDesc) ? errDesc : "Failed to obtain GitHub access token");
        }

        HttpHeaders apiHeaders = new HttpHeaders();
        apiHeaders.setBearerAuth(accessToken);
        apiHeaders.set("Accept", "application/vnd.github+json");
        apiHeaders.set("User-Agent", "BBeauty-Salon-App");

        ResponseEntity<Map<String, Object>> userResp = restTemplate.exchange(
                "https://api.github.com/user",
                HttpMethod.GET,
                new HttpEntity<>(apiHeaders),
                new ParameterizedTypeReference<>() {}
        );

        Map<String, Object> profile = userResp.getBody();
        if (profile == null) {
            throw new Exception("Unable to fetch GitHub profile");
        }

        String login = asString(profile.get("login"));
        String email = asString(profile.get("email"));
        String name = asString(profile.get("name"));

        if (!isNotBlank(email)) {
            email = fetchGithubPrimaryEmail(apiHeaders);
        }
        if (!isNotBlank(email) && isNotBlank(login)) {
            email = login + "@users.noreply.github.com";
        }
        if (!isNotBlank(email)) {
            throw new Exception("Unable to determine email from GitHub account");
        }

        return OAuthUserProfile.builder()
                .provider("GITHUB")
                .providerId(String.valueOf(profile.get("id")))
                .email(email)
                .fullName(isNotBlank(name) ? name : (isNotBlank(login) ? login : email.split("@")[0]))
                .username(sanitizeUsername(isNotBlank(login) ? login : email.split("@")[0]))
                .avatarUrl(asString(profile.get("avatar_url")))
                .build();
    }

    private String fetchGithubPrimaryEmail(HttpHeaders apiHeaders) {
        try {
            ResponseEntity<List<Map<String, Object>>> emailsResp = restTemplate.exchange(
                    "https://api.github.com/user/emails",
                    HttpMethod.GET,
                    new HttpEntity<>(apiHeaders),
                    new ParameterizedTypeReference<>() {}
            );
            List<Map<String, Object>> emails = emailsResp.getBody();
            if (emails != null) {
                for (Map<String, Object> item : emails) {
                    if (Boolean.TRUE.equals(item.get("primary")) && Boolean.TRUE.equals(item.get("verified"))) {
                        return asString(item.get("email"));
                    }
                }
                for (Map<String, Object> item : emails) {
                    if (Boolean.TRUE.equals(item.get("verified"))) {
                        return asString(item.get("email"));
                    }
                }
                if (!emails.isEmpty()) {
                    return asString(emails.get(0).get("email"));
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private OAuthUserProfile exchangeLinkedinCode(String code, String redirectUri) throws Exception {
        if (!isDirectConfigured("linkedin")) {
            throw new IllegalStateException("LINKEDIN_CLIENT_ID and LINKEDIN_CLIENT_SECRET are not configured.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("client_id", linkedinClientId);
        form.add("client_secret", linkedinClientSecret);

        ResponseEntity<Map<String, Object>> tokenResp = restTemplate.exchange(
                "https://www.linkedin.com/oauth/v2/accessToken",
                HttpMethod.POST,
                new HttpEntity<>(form, headers),
                new ParameterizedTypeReference<>() {}
        );

        String accessToken = tokenResp.getBody() != null ? asString(tokenResp.getBody().get("access_token")) : null;
        if (!isNotBlank(accessToken)) {
            throw new Exception("Failed to obtain LinkedIn access token");
        }

        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setBearerAuth(accessToken);

        ResponseEntity<Map<String, Object>> userResp = restTemplate.exchange(
                "https://api.linkedin.com/v2/userinfo",
                HttpMethod.GET,
                new HttpEntity<>(userHeaders),
                new ParameterizedTypeReference<>() {}
        );

        Map<String, Object> profile = userResp.getBody();
        if (profile == null || !isNotBlank(asString(profile.get("email")))) {
            throw new Exception("LinkedIn account did not return an email address. Ensure 'Sign In with LinkedIn using OpenID Connect' is enabled.");
        }

        String email = asString(profile.get("email"));
        String name = asString(profile.get("name"));
        if (!isNotBlank(name)) {
            String given = asString(profile.get("given_name"));
            String family = asString(profile.get("family_name"));
            name = ((given != null ? given : "") + " " + (family != null ? family : "")).trim();
        }

        return OAuthUserProfile.builder()
                .provider("LINKEDIN")
                .providerId(asString(profile.get("sub")))
                .email(email)
                .fullName(isNotBlank(name) ? name : email.split("@")[0])
                .username(sanitizeUsername(email.split("@")[0]))
                .avatarUrl(asString(profile.get("picture")))
                .build();
    }

    private String sanitizeUsername(String raw) {
        if (!isNotBlank(raw)) return "user" + System.currentTimeMillis();
        String cleaned = raw.toLowerCase().replaceAll("[^a-z0-9._-]", "");
        return cleaned.isEmpty() ? "user" + System.currentTimeMillis() : cleaned;
    }

    private String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private boolean isNotBlank(String val) {
        return val != null && !val.trim().isEmpty();
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return "";
        return Character.toUpperCase(str.charAt(0)) + str.substring(1);
    }
}
