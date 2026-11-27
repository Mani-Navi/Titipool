package com.VTT.V10.auth;

import com.VTT.V10.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.function.Function;

@Slf4j
@Service
public class JwtService {

    private static final String ISSUER = "vtt-api";
    private static final String AUDIENCE = "vtt-client";

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expiration:86400000}")
    private long jwtExpirationMs;

    @Value("${jwt.refresh-expiration:2592000000}")
    private long refreshExpirationMs;

    private SecretKey cachedSignInKey;
    private JwtParser cachedJwtParser;

    @PostConstruct
    public void initKey() {
        if (secretKey == null || secretKey.trim().length() < 32) {
            throw new IllegalStateException("تنظیمات امنیتی بحرانی: طول کلید jwt.secret باید حداقل ۳۲ کاراکتر باشد");
        }

        SecretKey resolvedKey = null;
        try {
            byte[] keyBytes = Decoders.BASE64.decode(secretKey);
            if (keyBytes.length >= 32) {
                resolvedKey = Keys.hmacShaKeyFor(keyBytes);
            }
        } catch (Exception ignored) {
        }

        if (resolvedKey == null) {
            byte[] utf8Bytes = secretKey.getBytes(StandardCharsets.UTF_8);
            resolvedKey = Keys.hmacShaKeyFor(utf8Bytes);
        }

        this.cachedSignInKey = resolvedKey;
        this.cachedJwtParser = Jwts.parser()
                .verifyWith(this.cachedSignInKey)
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build();
    }

    public String generateToken(User user) {
        return buildToken(user, jwtExpirationMs, "ACCESS");
    }

    public String generateRefreshToken(User user) {
        return buildToken(user, refreshExpirationMs, "REFRESH");
    }

    /**
     * Generates a short-lived signed stateless ticket for multi-step security flows
     * (e.g. PHONE_REGISTRATION or PHONE_CHANGE_AUTHORIZED).
     */
    public String generatePurposeTicket(String subject, String purpose, long expirationMs) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(subject)
                .claim("type", "TICKET")
                .claim("purpose", purpose)
                .issuedAt(new Date(now))
                .notBefore(new Date(now - 1000))
                .expiration(new Date(now + expirationMs))
                .signWith(cachedSignInKey, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Validates a purpose-bound ticket and extracts its subject if valid.
     */
    public String validatePurposeTicket(String ticket, String expectedPurpose) {
        if (ticket == null || ticket.isBlank()) return null;
        try {
            Claims claims = cachedJwtParser.parseSignedClaims(ticket).getPayload();
            String type = claims.get("type", String.class);
            String purpose = claims.get("purpose", String.class);
            if (!"TICKET".equals(type) || !expectedPurpose.equals(purpose)) {
                return null;
            }
            return claims.getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    private String buildToken(User user, long expirationMs, String tokenType) {
        String userIdStr = user.getId() != null ? user.getId().toString() : "";
        long now = System.currentTimeMillis();

        return Jwts.builder()
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(user.getEmail())
                .claim("userId", userIdStr)
                .claim("username", user.getUsername())
                .claim("email", PhoneNumberUtils.isInternalPhoneEmail(user.getEmail()) ? "" : user.getEmail())
                .claim("phone", user.getPhoneNumber() != null ? user.getPhoneNumber() : "")
                .claim("avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "")
                .claim("tv", user.getTokenVersion())
                .claim("type", tokenType)
                .issuedAt(new Date(now))
                .notBefore(new Date(now - 1000))
                .expiration(new Date(now + expirationMs))
                .signWith(cachedSignInKey, Jwts.SIG.HS256)
                .compact();
    }

    public long getRefreshExpirationSeconds() {
        return refreshExpirationMs / 1000L;
    }

    public String validateAndExtractEmail(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = cachedJwtParser.parseSignedClaims(token).getPayload();
            String type = claims.get("type", String.class);
            if ("TICKET".equals(type)) {
                return null; // Purpose tickets cannot be used as API session tokens
            }
            String email = claims.getSubject();
            return (email != null && !email.isBlank()) ? email : null;
        } catch (ExpiredJwtException e) {
            if (log.isDebugEnabled()) {
                log.debug("JWT token expired: {}", e.getMessage());
            }
            return null;
        } catch (JwtException | IllegalArgumentException e) {
            if (log.isDebugEnabled()) {
                log.debug("Invalid JWT token: {}", e.getMessage());
            }
            return null;
        }
    }

    public Integer extractTokenVersion(String token) {
        try {
            Claims claims = cachedJwtParser.parseSignedClaims(token).getPayload();
            return claims.get("tv", Integer.class);
        } catch (Exception e) {
            return null;
        }
    }

    public String extractEmail(String token) {
        return validateAndExtractEmail(token);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = cachedJwtParser.parseSignedClaims(token).getPayload();
        return claimsResolver.apply(claims);
    }

    public boolean isTokenValid(String token, String userEmail) {
        String extracted = validateAndExtractEmail(token);
        return extracted != null && extracted.equalsIgnoreCase(userEmail);
    }

    public boolean validateToken(String token) {
        return validateAndExtractEmail(token) != null;
    }
}