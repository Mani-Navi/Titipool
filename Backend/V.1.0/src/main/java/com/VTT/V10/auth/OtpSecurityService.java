package com.VTT.V10.auth;

import com.VTT.V10.sms.SmsService;
import com.VTT.V10.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Hardened OTP generation and verification engine implementing OWASP ASVS guidelines:
 * - Multi-tier anti-SMS-bombing rate limits (120s cooldown, 5/hr & 10/day per phone, 10/hr per IP)
 * - Salted SHA-256 code hashing (zero plaintext OTP storage)
 * - Strict 5-attempt lockout with constant-time comparison
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OtpSecurityService {

    public static final int OTP_COOLDOWN_SECONDS = 120;
    public static final int OTP_VALIDITY_MINUTES = 2;
    private static final int MAX_PER_PHONE_HOUR = 5;
    private static final int MAX_PER_PHONE_DAY = 10;
    private static final int MAX_PER_IP_HOUR = 10;
    private static final int MAX_VERIFY_ATTEMPTS = 5;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OtpCodeRepository otpCodeRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final SmsService smsService;

    @Transactional
    public void issueAndSendOtp(String normalizedPhone, OtpCode.OtpPurpose purpose, User user, String clientIp) {
        LocalDateTime now = LocalDateTime.now();

        // ۱. بررسی فاصله زمانی ۱۲۰ ثانیه‌ای از آخرین پیامک برای همین شماره و هدف
        otpCodeRepository.findTopByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(normalizedPhone, purpose)
                .ifPresent(latest -> {
                    long elapsedSec = Duration.between(latest.getCreatedAt(), now).getSeconds();
                    if (elapsedSec < OTP_COOLDOWN_SECONDS) {
                        long remaining = OTP_COOLDOWN_SECONDS - elapsedSec;
                        throw new ResponseStatusException(
                                HttpStatus.TOO_MANY_REQUESTS,
                                "لطفاً " + remaining + " ثانیه دیگر برای دریافت کد جدید صبر کنید"
                        );
                    }
                });

        // ۲. بررسی سقف ۵ پیامک در ساعت و ۱۰ پیامک در ۲۴ ساعت به ازای هر شماره
        long sentLastHour = otpCodeRepository.countByPhoneNumberAndCreatedAtAfter(normalizedPhone, now.minusHours(1));
        if (sentLastHour >= MAX_PER_PHONE_HOUR) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "تعداد درخواست‌های کد تایید برای این شماره بیش از حد مجاز است. لطفاً یک ساعت دیگر تلاش کنید"
            );
        }

        long sentLastDay = otpCodeRepository.countByPhoneNumberAndCreatedAtAfter(normalizedPhone, now.minusHours(24));
        if (sentLastDay >= MAX_PER_PHONE_DAY) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "سقف روزانه ارسال پیامک برای این شماره تکمیل شده است"
            );
        }

        // ۳. بررسی سقف ۱۰ پیامک در ساعت به ازای هر IP (ضد SMS Bombing)
        if (clientIp != null && !clientIp.isBlank()) {
            long ipCount = otpCodeRepository.countByIpAddressAndCreatedAtAfter(clientIp, now.minusHours(1));
            if (ipCount >= MAX_PER_IP_HOUR) {
                log.warn("SECURITY_ALERT: SMS rate limit exceeded for IP {}", clientIp);
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "تعداد درخواست‌های پیامک از آی‌پی شما بیش از حد مجاز است"
                );
            }
        }

        // ۴. باطل کردن کدهای قبلی استفاده‌نشده
        otpCodeRepository.invalidatePreviousCodes(normalizedPhone, purpose, now);

        // ۵. تولید کد ۶ رقمی تصادفی امن و ذخیره هش SHA-256 آن
        String rawCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        String saltedHash = hashOtp(normalizedPhone, purpose, rawCode);

        OtpCode otp = OtpCode.builder()
                .phoneNumber(normalizedPhone)
                .codeHash(saltedHash)
                .purpose(purpose)
                .user(user)
                .attempts(0)
                .maxAttempts(MAX_VERIFY_ATTEMPTS)
                .ipAddress(clientIp)
                .expiresAt(now.plusMinutes(OTP_VALIDITY_MINUTES))
                .build();

        otpCodeRepository.save(otp);
        smsService.sendOtpCode(normalizedPhone, rawCode);
    }

    @Transactional
    public void verifyAndConsumeOtp(String normalizedPhone, OtpCode.OtpPurpose purpose, String rawCode) {
        if (rawCode == null || !rawCode.trim().matches("^\\d{6}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد تایید باید دقیقاً ۶ رقم عددی باشد");
        }

        LocalDateTime now = LocalDateTime.now();
        OtpCode otp = otpCodeRepository
                .findTopByPhoneNumberAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(normalizedPhone, purpose)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "کد تایید معتبری یافت نشد. لطفاً مجدداً درخواست کد بدهید"
                ));

        if (now.isAfter(otp.getExpiresAt())) {
            otp.setUsedAt(now);
            otpCodeRepository.save(otp);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد تایید منقضی شده است. لطفاً کد جدید دریافت کنید");
        }

        if (otp.getAttempts() >= otp.getMaxAttempts()) {
            otp.setUsedAt(now);
            otpCodeRepository.save(otp);
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "تعداد تلاش‌های اشتباه بیش از حد مجاز بود. لطفاً کد جدید دریافت کنید"
            );
        }

        String candidateHash = hashOtp(normalizedPhone, purpose, rawCode.trim());
        if (!PhoneNumberUtils.constantTimeEquals(candidateHash, otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            if (otp.getAttempts() >= otp.getMaxAttempts()) {
                otp.setUsedAt(now);
            }
            otpCodeRepository.save(otp);

            int remaining = Math.max(0, otp.getMaxAttempts() - otp.getAttempts());
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    remaining > 0
                            ? "کد وارد شده اشتباه است (" + remaining + " تلاش باقی‌مانده)"
                            : "کد تایید به دلیل تلاش‌های اشتباه باطل شد. لطفاً کد جدید دریافت کنید"
            );
        }

        // مصرف کد (یک‌بارمصرف قطعی)
        otp.setUsedAt(now);
        otpCodeRepository.save(otp);
    }

    private String hashOtp(String normalizedPhone, OtpCode.OtpPurpose purpose, String rawCode) {
        return PhoneNumberUtils.sha256Hex(normalizedPhone + "|" + purpose.name() + "|" + rawCode);
    }

    /**
     * Scheduled hourly cleanup removing expired OTP codes and reset tokens older than 24 hours.
     */
    @Scheduled(fixedRate = 3_600_000L)
    @Transactional
    public void cleanupExpiredSecurityTokens() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(24);
        int deletedOtps = otpCodeRepository.deleteExpiredOlderThan(cutoff);
        int deletedResets = passwordResetTokenRepository.deleteExpiredOlderThan(cutoff);
        if (deletedOtps > 0 || deletedResets > 0) {
            log.info("Security cleanup removed {} expired OTPs and {} expired reset tokens", deletedOtps, deletedResets);
        }
    }
}