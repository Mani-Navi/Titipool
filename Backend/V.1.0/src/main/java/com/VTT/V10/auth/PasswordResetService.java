package com.VTT.V10.auth;

import com.VTT.V10.sms.SmsService;
import com.VTT.V10.user.User;
import com.VTT.V10.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * OWASP-compliant SMS one-time link password reset service.
 * - Anti-enumeration responses
 * - 256-bit cryptographically random tokens (only SHA-256 hash stored in DB)
 * - Strict 15-minute expiry and single-use consumption
 * - Global session revocation via user.tokenVersion increment
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private static final int RESET_TOKEN_EXPIRY_MINUTES = 15;
    private static final int MAX_RESETS_PER_HOUR = 3;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final SmsService smsService;

    @Transactional
    public Map<String, Object> requestPasswordReset(String rawIdentifier, String clientIp) {
        if (rawIdentifier == null || rawIdentifier.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "شماره موبایل یا ایمیل الزامی است");
        }

        String trimmed = rawIdentifier.trim();
        Optional<User> userOpt = Optional.empty();

        if (trimmed.contains("@")) {
            userOpt = userRepository.findByEmail(trimmed.toLowerCase());
        } else {
            try {
                String e164Phone = PhoneNumberUtils.normalizeIranMobile(trimmed);
                userOpt = userRepository.findByPhoneNumber(e164Phone);
            } catch (ResponseStatusException ignored) {
                // Anti-enumeration: do not reveal format/existence mismatches
            }
        }

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.isPhoneVerified() && user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
                LocalDateTime now = LocalDateTime.now();
                long recentCount = resetTokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minusHours(1));
                if (recentCount >= MAX_RESETS_PER_HOUR) {
                    throw new ResponseStatusException(
                            HttpStatus.TOO_MANY_REQUESTS,
                            "تعداد درخواست‌های بازیابی رمز عبور بیش از حد مجاز است. لطفاً یک ساعت دیگر تلاش کنید"
                    );
                }

                // باطل کردن لینک‌های قبلی
                resetTokenRepository.invalidatePreviousTokensForUser(user.getId(), now);

                // تولید توکن ۲۵۶ بیتی امن
                byte[] tokenBytes = new byte[32];
                SECURE_RANDOM.nextBytes(tokenBytes);
                String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
                String tokenHash = PhoneNumberUtils.sha256Hex(rawToken);

                PasswordResetToken resetToken = PasswordResetToken.builder()
                        .user(user)
                        .tokenHash(tokenHash)
                        .ipAddress(clientIp)
                        .expiresAt(now.plusMinutes(RESET_TOKEN_EXPIRY_MINUTES))
                        .build();

                resetTokenRepository.save(resetToken);
                smsService.sendPasswordResetLink(user.getPhoneNumber(), rawToken);
                log.info("Dispatched one-time password reset SMS for user {}", user.getId());
            }
        }

        // پاسخ همیشه یکسان جهت جلوگیری از کشف کاربران (Anti-Enumeration)
        return Map.of(
                "message", "در صورت وجود حساب با شماره تاییدشده، لینک یک‌بارمصرف بازنشانی رمز عبور به موبایل شما پیامک شد."
        );
    }

    @Transactional(readOnly = true)
    public Map<String, Object> validateResetToken(String rawToken) {
        PasswordResetToken resetToken = resolveValidToken(rawToken);
        return Map.of(
                "valid", true,
                "username", resetToken.getUser().getUsername()
        );
    }

    @Transactional
    public Map<String, Object> confirmPasswordReset(String rawToken, String newPassword) {
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "رمز عبور جدید باید بین ۸ تا ۷۲ کاراکتر باشد");
        }

        PasswordResetToken resetToken = resolveValidToken(rawToken);
        User user = resetToken.getUser();
        LocalDateTime now = LocalDateTime.now();

        // مصرف یک‌بارمصرف توکن + ابطال سایر توکن‌های کاربر
        resetToken.setUsedAt(now);
        resetTokenRepository.save(resetToken);
        resetTokenRepository.invalidatePreviousTokensForUser(user.getId(), now);

        // تغییر رمز عبور + ابطال تمام نشست‌های فعال قبلی با افزایش tokenVersion
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);

        log.info("Password successfully reset and prior sessions revoked for user {}", user.getId());

        return Map.of("message", "رمز عبور شما با موفقیت تغییر یافت. اکنون می‌توانید با رمز جدید وارد شوید.");
    }

    private PasswordResetToken resolveValidToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "لینک بازنشانی رمز عبور نامعتبر است");
        }

        String hash = PhoneNumberUtils.sha256Hex(rawToken.trim());
        PasswordResetToken token = resetTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "لینک بازنشانی نامعتبر یا منقضی شده است"
                ));

        if (token.getUsedAt() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "این لینک قبلاً استفاده شده است و دیگر معتبر نیست");
        }

        if (LocalDateTime.now().isAfter(token.getExpiresAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "مهلت ۱۵ دقیقه‌ای این لینک به پایان رسیده است");
        }

        return token;
    }
}