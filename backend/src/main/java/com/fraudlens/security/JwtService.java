package com.fraudlens.security;

import com.fraudlens.config.FraudLensProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class JwtService {

    private static final Base64.Encoder B64_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DEC = Base64.getUrlDecoder();

    private final FraudLensProperties properties;
    private final ObjectMapper objectMapper;

    public JwtService(FraudLensProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public String generateToken(String username, String role, String displayName) {
        long nowSec = Instant.now().getEpochSecond();
        long expSec = nowSec + (properties.getSecurity().getTokenTtlMinutes() * 60L);
        String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        String payloadJson = serialize(Map.of(
                "sub", username,
                "role", role,
                "name", displayName,
                "iat", nowSec,
                "exp", expSec));

        String header = B64_ENC.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        String payload = B64_ENC.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = header + "." + payload;
        String sig = sign(signingInput);
        return signingInput + "." + sig;
    }

    public JwtClaims parseAndVerify(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        if (!MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        try {
            byte[] payloadBytes = B64_DEC.decode(parts[1]);
            JsonNode node = objectMapper.readTree(payloadBytes);
            long exp = node.get("exp").asLong(0L);
            if (Instant.now().getEpochSecond() > exp) {
                return null;
            }
            return new JwtClaims(
                    node.get("sub").asString(),
                    node.get("role").asString(),
                    node.has("name") ? node.get("name").asString() : node.get("sub").asString());
        } catch (Exception ex) {
            return null;
        }
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            byte[] keyBytes = properties.getSecurity().getJwtSecret().getBytes(StandardCharsets.UTF_8);
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            return B64_ENC.encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to sign JWT", ex);
        }
    }

    private String serialize(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to serialize JWT payload", ex);
        }
    }

    public record JwtClaims(String username, String role, String displayName) {
    }
}
