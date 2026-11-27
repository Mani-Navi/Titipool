package com.VTT.V10.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Development/testing SMS provider logging OTP codes and reset links safely without external API charges.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "sms.provider", havingValue = "mock", matchIfMissing = true)
public class MockSmsService implements SmsService {

    @Value("${app.frontend-url:https://titipoolgames.ir}")
    private String frontendUrl;

    @Async("generalTaskExecutor")
    @Override
    public void sendOtpCode(String phoneNumber, String otpCode) {
        log.info("📲 [MOCK SMS OTP] To: {} | Code: [{}] (valid 2 min)", phoneNumber, otpCode);
    }

    @Async("generalTaskExecutor")
    @Override
    public void sendPasswordResetLink(String phoneNumber, String resetToken) {
        String resetUrl = frontendUrl.replaceAll("/+$", "") + "/reset-password?t=" + resetToken;
        log.info("📲 [MOCK SMS RESET] To: {} | Link: {}", phoneNumber, resetUrl);
    }
}