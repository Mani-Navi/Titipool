package com.VTT.V10.auth;

import com.VTT.V10.auth.dto.*;
import com.VTT.V10.room.RoomMemberRepository;
import com.VTT.V10.user.User;
import com.VTT.V10.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Authentication service handling Email/Password credentials, fast Google OAuth verification,
 * real email domain validation, token version revocation, and JWT refresh rotation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final String OAUTH_NO_PASSWORD_MARKER = "OAUTH_NO_PASSWORD";

    private static final Pattern STRICT_EMAIL_PATTERN =
            Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,15}$");

    private static final Set<String> BLOCKED_EMAIL_DOMAINS = Set.of(
            "example.com", "example.org", "example.net", "example.edu",
            "test.com", "test.org", "test.ir", "localhost", "invalid.com",
            "tempmail.com", "temp-mail.org", "mailinator.com", "guerrillamail.com",
            "10minutemail.com", "yopmail.com", "trashmail.com", "fakeinbox.com",
            "sharklasers.com", "getnada.com", "maildrop.cc", "dispostable.com"
    );

    private static final Set<String> BLOCKED_TLDS = Set.of(
            "example", "test", "invalid", "localhost", "local"
    );

    private final UserRepository userRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    @Value("${google.client-id:}")
    private String googleClientId;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    /**
     * Returns true only when the user has a real BCrypt password hash (not an OAuth/passwordless sentinel).
     */
    public static boolean hasUsablePassword(User user) {
        if (user == null || user.getPassword() == null) return false;
        String hash = user.getPassword();
        return hash.startsWith("$2a$") || hash.startsWith("$2b$") || hash.startsWith("$2y$");
    }

    /**
     * Validates that the email belongs to a real domain and blocks reserved/test/disposable domains.
     */
    public static void validateRealEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ایمیل الزامی است");
        }
        String clean = email.trim().toLowerCase();
        if (PhoneNumberUtils.isInternalPhoneEmail(clean)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "فرمت ایمیل نامعتبر است");
        }
        if (!STRICT_EMAIL_PATTERN.matcher(clean).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "فرمت ایمیل نامعتبر است");
        }

        int atIdx = clean.lastIndexOf('@');
        if (atIdx < 2 || atIdx >= clean.length() - 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "آدرس ایمیل وارد شده معتبر نیست");
        }

        String domain = clean.substring(atIdx + 1);
        if (domain.startsWith(".") || domain.endsWith(".") || domain.contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "دامنه ایمیل نامعتبر است");
        }

        String[] segments = domain.split("\\.");
        String sld = segments[0];
        String tld = segments[segments.length - 1];

        if (BLOCKED_EMAIL_DOMAINS.contains(domain)
                || BLOCKED_TLDS.contains(tld)
                || BLOCKED_TLDS.contains(sld)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "لطفاً یک آدرس ایمیل واقعی و معتبر وارد کنید (دامنه‌های آزمایشی مانند example مجاز نیستند)"
            );
        }
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        String username = request.getUsername().trim();

        validateRealEmail(email);

        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این ایمیل قبلاً ثبت شده است");
        }
        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این نام کاربری قبلاً انتخاب شده است");
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .isEmailVerified(false)
                .isPhoneVerified(false)
                .isPremium(false)
                .build();

        user = userRepository.save(user);

        String token = jwtService.generateToken(user);
        UserDto userDto = buildUserDto(user);

        return AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .username(user.getUsername())
                .email(userDto.getEmail())
                .user(userDto)
                .build();
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        if (PhoneNumberUtils.isInternalPhoneEmail(email)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ایمیل یا رمز عبور اشتباه است");
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ایمیل یا رمز عبور اشتباه است"));

        if (!hasUsablePassword(user)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "این حساب بدون رمز عبور ساخته شده است. لطفاً با گوگل یا شماره موبایل وارد شوید و در پروفایل رمز عبور تعیین کنید."
            );
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ایمیل یا رمز عبور اشتباه است");
        }

        String token = jwtService.generateToken(user);
        UserDto userDto = buildUserDto(user);

        return AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .username(user.getUsername())
                .email(userDto.getEmail())
                .user(userDto)
                .build();
    }

    @Transactional(readOnly = true)
    public AuthResponse refreshAccessToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || !jwtService.validateToken(refreshToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "نشست کاربری منقضی شده است، لطفاً مجدداً وارد شوید");
        }

        String email = jwtService.extractEmail(refreshToken);
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "توکن بازیابی نامعتبر است");
        }

        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "کاربر یافت نشد"));

        // بررسی ابطال سراسری نشست پس از تغییر یا بازیابی رمز عبور
        Integer tokenVer = jwtService.extractTokenVersion(refreshToken);
        if (tokenVer != null && tokenVer != user.getTokenVersion()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "رمز عبور این حساب اخیراً تغییر یافته است. لطفاً مجدداً وارد شوید"
            );
        }

        String newAccessToken = jwtService.generateToken(user);
        UserDto userDto = buildUserDto(user);

        return AuthResponse.builder()
                .token(newAccessToken)
                .userId(user.getId())
                .username(user.getUsername())
                .email(userDto.getEmail())
                .user(userDto)
                .build();
    }

    public String createRefreshTokenForEmail(String email) {
        if (email == null || email.isBlank()) return "";
        return userRepository.findByEmail(email.trim().toLowerCase())
                .map(jwtService::generateRefreshToken)
                .orElse("");
    }

    public String createRefreshTokenForUserId(UUID userId) {
        if (userId == null) return "";
        return userRepository.findById(userId)
                .map(jwtService::generateRefreshToken)
                .orElse("");
    }

    public long getRefreshMaxAgeSeconds() {
        return jwtService.getRefreshExpirationSeconds();
    }

    @Transactional
    public AuthResponse loginWithGoogle(GoogleAuthRequest request) {
        if (googleClientId == null || googleClientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "ورود با گوگل در سرور تنظیم نشده است");
        }

        if (request.getIdToken() == null || request.getIdToken().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "توکن گوگل نمی‌تواند خالی باشد");
        }

        VerifiedGoogleUser googleUser = verifyGoogleTokenFast(request.getIdToken());
        if (googleUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "اعتبارسنجی حساب گوگل ناموفق بود");
        }

        String email = googleUser.email().trim().toLowerCase();
        Optional<User> existingUserOpt = userRepository.findByEmail(email);
        User user;

        if (existingUserOpt.isPresent()) {
            user = existingUserOpt.get();
            boolean shouldUpdate = false;

            if (user.getGoogleId() == null) {
                user.setGoogleId(googleUser.sub());
                shouldUpdate = true;
            }
            if (!user.isEmailVerified()) {
                user.setEmailVerified(true);
                shouldUpdate = true;
            }
            if (user.getAvatarUrl() == null && googleUser.picture() != null) {
                user.setAvatarUrl(googleUser.picture());
                shouldUpdate = true;
            }

            if (shouldUpdate) {
                user = userRepository.save(user);
            }
            log.info("Google Sign-In: Existing account logged in for [{}]", email);
        } else {
            String baseUsername = (googleUser.name() != null
                    ? googleUser.name().replaceAll("[^a-zA-Z0-9_]", "_").toLowerCase()
                    : email.split("@")[0].replaceAll("[^a-zA-Z0-9_]", "_"));
            if (baseUsername.length() < 3) {
                baseUsername = "user_" + baseUsername;
            }
            if (baseUsername.length() > 30) {
                baseUsername = baseUsername.substring(0, 30);
            }

            String generatedUsername = baseUsername + "_" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (userRepository.existsByUsername(generatedUsername)) {
                generatedUsername = "user_" + UUID.randomUUID().toString().substring(0, 8);
            }

            User newUser = User.builder()
                    .email(email)
                    .username(generatedUsername)
                    .avatarUrl(googleUser.picture())
                    .googleId(googleUser.sub())
                    .isEmailVerified(true)
                    .isPhoneVerified(false)
                    .isPremium(false)
                    .password(OAUTH_NO_PASSWORD_MARKER)
                    .build();

            user = userRepository.save(newUser);
            log.info("Google Sign-In: New account created for [{}], username [{}]", email, generatedUsername);
        }

        String token = jwtService.generateToken(user);
        UserDto userDto = buildUserDto(user);

        return AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .username(user.getUsername())
                .email(userDto.getEmail())
                .user(userDto)
                .build();
    }

    private VerifiedGoogleUser verifyGoogleTokenFast(String idTokenString) {
        try {
            HttpRequest tokenInfoReq = HttpRequest.newBuilder()
                    .uri(URI.create("https://oauth2.googleapis.com/tokeninfo?id_token=" + idTokenString.trim()))
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> resp = httpClient.send(tokenInfoReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200 && resp.body() != null) {
                JsonNode node = objectMapper.readTree(resp.body());
                String aud = node.hasNonNull("aud") ? node.get("aud").asText() : "";

                if (googleClientId.trim().equals(aud)) {
                    String email = node.hasNonNull("email") ? node.get("email").asText() : null;
                    String name = node.hasNonNull("name") ? node.get("name").asText() : null;
                    String picture = node.hasNonNull("picture") ? node.get("picture").asText() : null;
                    String sub = node.hasNonNull("sub") ? node.get("sub").asText() : null;

                    if (email != null && !email.isBlank()) {
                        return new VerifiedGoogleUser(email, name, picture, sub);
                    }
                } else {
                    log.warn("Google token rejected: aud [{}] does not match server clientId", aud);
                }
            } else {
                log.warn("Google tokeninfo rejected token with status {}", resp.statusCode());
            }
        } catch (Exception ex) {
            log.error("Google token verification error: {}", ex.getMessage());
        }
        return null;
    }

    private record VerifiedGoogleUser(String email, String name, String picture, String sub) {}

    private UserDto buildUserDto(User user) {
        long rooms = roomMemberRepository.countByUserId(user.getId());
        String publicEmail = PhoneNumberUtils.isInternalPhoneEmail(user.getEmail()) ? null : user.getEmail();

        return UserDto.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(publicEmail)
                .phoneNumber(user.getPhoneNumber())
                .avatarUrl(user.getAvatarUrl())
                .isEmailVerified(user.isEmailVerified())
                .isPhoneVerified(user.isPhoneVerified())
                .isPremium(user.isPremium())
                .hasPassword(hasUsablePassword(user))
                .hasGoogle(user.getGoogleId() != null && !user.getGoogleId().isBlank())
                .roomsCount(rooms)
                .createdAt(user.getCreatedAt())
                .build();
    }
}