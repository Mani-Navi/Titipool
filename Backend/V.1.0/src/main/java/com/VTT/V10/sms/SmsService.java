package com.VTT.V10.sms;

/**
 * Abstraction layer for transactional SMS delivery (OTP codes & password reset links).
 * Supports seamless swapping between Mock console output and Iranian pattern SMS providers (SMS.ir, Kavenegar, etc.).
 */
public interface SmsService {

    /**
     * Dispatches a 6-digit verification OTP code asynchronously.
     *
     * @param phoneNumber normalized E.164 phone number (+989xxxxxxxxx)
     * @param otpCode     6-digit numeric verification code
     */
    void sendOtpCode(String phoneNumber, String otpCode);

    /**
     * Dispatches a one-time password reset link asynchronously.
     *
     * @param phoneNumber normalized E.164 phone number (+989xxxxxxxxx)
     * @param resetToken  raw one-time reset token appended to the reset URL
     */
    void sendPasswordResetLink(String phoneNumber, String resetToken);
}