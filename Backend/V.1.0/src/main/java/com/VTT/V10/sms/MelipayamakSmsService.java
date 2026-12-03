package com.VTT.V10.sms;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Production Melipayamak (ملی‌پیامک) service-line pattern SMS provider.
 * Supports both new Console API (shared token) and classic REST API (username + password/apiKey).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "sms.provider", havingValue = "melipayamak")
public class MelipayamakSmsService implements SmsService {

    private static final String CLASSIC_REST_ENDPOINT = "https://rest.payamak-panel.com/api/SendSMS/BaseServiceNumber";
    private static final String CONSOLE_SHARED_ENDPOINT_PREFIX = "https://console.melipayamak.com/api/send/shared/";

    private final ObjectMapper objectMapper;

    @Value("${sms.melipayamak.api-token:}")
    private String apiToken;

    @Value("${sms.melipayamak.username:}")
    private String username;

    @Value("${sms.melipayamak.password:}")
    private String password;

    @Value("${sms.melipayamak.otp-body-id:0}")
    private int otpBodyId;

    @Value("${sms.melipayamak.reset-body-id:0}")
    private int resetBodyId;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Async("generalTaskExecutor")
    @Override
    public void sendOtpCode(String phoneNumber, String otpCode) {
        if (otpBodyId <= 0) {
            log.error("Melipayamak OTP configuration missing: otp-body-id is not set");
            return;
        }
        sendPattern(phoneNumber, otpBodyId, otpCode);
    }

    @Async("generalTaskExecutor")
    @Override
    public void sendPasswordResetLink(String phoneNumber, String resetToken) {
        if (resetBodyId <= 0) {
            log.error("Melipayamak Reset Password configuration missing: reset-body-id is not set");
            return;
        }
        sendPattern(phoneNumber, resetBodyId, resetToken);
    }

    private void sendPattern(String e164Phone, int bodyId, String argValue) {
        try {
            String localMobile = e164Phone.startsWith("+98")
                    ? "0" + e164Phone.substring(3)
                    : e164Phone;

            String targetUrl;
            Map<String, Object> payload;

            // اگر توکن کنسول جدید ملی‌پیامک ست شده باشد، از اندپوینت جدید استفاده می‌کند؛ وگرنه از REST کلاسیک
            if (apiToken != null && !apiToken.isBlank()) {
                targetUrl = CONSOLE_SHARED_ENDPOINT_PREFIX + apiToken.trim();
                payload = Map.of(
                        "bodyId", bodyId,
                        "to", localMobile,
                        "args", List.of(argValue)
                );
            } else {
                if (username == null || username.isBlank() || password == null || password.isBlank()) {
                    log.error("Melipayamak credentials missing (provide api-token OR username+password)");
                    return;
                }
                targetUrl = CLASSIC_REST_ENDPOINT;
                payload = Map.of(
                        "username", username.trim(),
                        "password", password.trim(),
                        "text", argValue,
                        "to", localMobile,
                        "bodyId", bodyId
                );
            }

            String jsonBody = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Melipayamak pattern [bodyId={}] dispatched to {} | resp={}",
                        bodyId, maskPhone(localMobile), response.body());
            } else {
                log.error("Melipayamak delivery failed [status={}]: {}", response.statusCode(), response.body());
            }
        } catch (Exception e) {
            log.error("Failed to dispatch SMS via Melipayamak: {}", e.getMessage());
        }
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return "***";
        return phone.substring(0, 4) + "***" + phone.substring(phone.length() - 3);
    }
}