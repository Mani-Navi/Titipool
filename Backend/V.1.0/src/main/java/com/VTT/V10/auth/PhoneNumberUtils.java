package com.VTT.V10.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Utility for normalizing Iranian mobile numbers to strict E.164 format (+989xxxxxxxxx)
 * and performing constant-time SHA-256 hashing for OTP codes and reset tokens.
 */
public final class PhoneNumberUtils {

    public static final String INTERNAL_PHONE_EMAIL_SUFFIX = "@phone.titipoolgames.ir";
    private static final Pattern IRAN_E164_PATTERN = Pattern.compile("^\\+989\\d{9}$");

    private PhoneNumberUtils() {}

    /**
     * Normalizes Persian/Arabic digits and local formats (09..., 9..., 00989..., +989...) to +989xxxxxxxxx.
     */
    public static String normalizeIranMobile(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "شماره موبایل الزامی است");
        }

        StringBuilder digits = new StringBuilder(rawPhone.length());
        for (int i = 0; i < rawPhone.length(); i++) {
            char c = rawPhone.charAt(i);
            if (c >= '۰' && c <= '۹') {
                digits.append((char) ('0' + (c - '۰')));
            } else if (c >= '٠' && c <= '٩') {
                digits.append((char) ('0' + (c - '٠')));
            } else if (c >= '0' && c <= '9') {
                digits.append(c);
            } else if (c == '+' && digits.isEmpty()) {
                digits.append('+');
            }
        }

        String cleaned = digits.toString();
        String e164;

        if (cleaned.startsWith("+989") && cleaned.length() == 13) {
            e164 = cleaned;
        } else if (cleaned.startsWith("00989") && cleaned.length() == 15) {
            e164 = "+" + cleaned.substring(2);
        } else if (cleaned.startsWith("989") && cleaned.length() == 12) {
            e164 = "+" + cleaned;
        } else if (cleaned.startsWith("09") && cleaned.length() == 11) {
            e164 = "+98" + cleaned.substring(1);
        } else if (cleaned.startsWith("9") && cleaned.length() == 10) {
            e164 = "+98" + cleaned;
        } else {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "فرمت شماره موبایل صحیح نیست (مثلاً 09123456789)"
            );
        }

        if (!IRAN_E164_PATTERN.matcher(e164).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "شماره موبایل وارد شده معتبر نیست"
            );
        }

        return e164;
    }

    /**
     * Converts +989123456789 to internal non-routable placeholder email for zero-breakage room/WS compatibility.
     */
    public static String toInternalPhoneEmail(String e164Phone) {
        String numericOnly = e164Phone.replace("+", "");
        return numericOnly + INTERNAL_PHONE_EMAIL_SUFFIX;
    }

    public static boolean isInternalPhoneEmail(String email) {
        return email != null && email.toLowerCase().endsWith(INTERNAL_PHONE_EMAIL_SUFFIX);
    }

    public static String maskPhone(String e164Phone) {
        if (e164Phone == null || e164Phone.length() < 10) return "09***";
        String local = e164Phone.startsWith("+98") ? "0" + e164Phone.substring(3) : e164Phone;
        return local.substring(0, 4) + "***" + local.substring(local.length() - 3);
    }

    public static String sha256Hex(String rawValue) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawValue.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }
}