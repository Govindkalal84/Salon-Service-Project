package com.zosh.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zosh.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AppJwtService {

    private static final String ISSUER = "bbeauty-user-service";
    private static final long ACCESS_TTL_SECONDS = 86_400L; // 24 hours
    private static final long REFRESH_TTL_SECONDS = 2_592_000L; // 30 days

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.jwt.secret:BBeautyAuraPlatformSuperSecureJwtSigningKey2026!}")
    private String jwtSecret;

    public String generateAccessToken(User user) throws Exception {
        return buildToken(user, "ACCESS", ACCESS_TTL_SECONDS);
    }

    public String generateRefreshToken(User user) throws Exception {
        return buildToken(user, "REFRESH", REFRESH_TTL_SECONDS);
    }

    private String buildToken(User user, String tokenType, long ttlSeconds) throws Exception {
        long now = Instant.now().getEpochSecond();

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("iss", ISSUER);
        payload.put("sub", user.getId() != null ? String.valueOf(user.getId()) : user.getEmail());
        payload.put("email", user.getEmail());
        payload.put("username", user.getUsername());
        payload.put("role", user.getRole() != null ? user.getRole().name() : "CUSTOMER");
        payload.put("tokenType", tokenType);
        payload.put("iat", now);
        payload.put("exp", now + ttlSeconds);

        String headerPart = base64UrlEncode(objectMapper.writeValueAsBytes(header));
        String payloadPart = base64UrlEncode(objectMapper.writeValueAsBytes(payload));
        String signingInput = headerPart + "." + payloadPart;
        String signaturePart = base64UrlEncode(hmacSha256(signingInput));

        return signingInput + "." + signaturePart;
    }

    public Map<String, Object> parseAndValidate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return null;
        }
        String token = rawToken.trim();
        if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
            token = token.substring(7).trim();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }

        try {
            String signingInput = parts[0] + "." + parts[1];
            byte[] expectedSig = hmacSha256(signingInput);
            byte[] actualSig = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, actualSig)) {
                return null;
            }

            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            if (!ISSUER.equals(claims.get("iss"))) {
                return null;
            }
            Object expObj = claims.get("exp");
            long exp = expObj instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(expObj));
            if (Instant.now().getEpochSecond() >= exp) {
                return null;
            }
            return claims;
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] hmacSha256(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(jwtSecret.getBytes(StandardCharsets.UTF_8));
        mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    private String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
