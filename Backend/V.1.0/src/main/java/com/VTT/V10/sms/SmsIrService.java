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
 * Production SMS.ir v1 Verify/Pattern API integration for fast transactional delivery
 * bypassing telecom promotional blacklists.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "sms.provider", havingValue = "smsir")
public class SmsIrService implements SmsService {

    private static final String SMS_IR_VERIFY_ENDPOINT = "https://api.sms.ir/v1/send/verify";

    private final ObjectMapper objectMapper;

    @Value("${sms.smsir.api-key:}")
    private String apiKey;

    @Value("${sms.smsir.otp-template-id:0}")
    private int otpTemplateId;

    @Value("${sms.smsir.reset-template-id:0}")
    private int resetTemplateId;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Async("generalTaskExecutor")
    @Override
    public void sendOtpCode(String phoneNumber, String otpCode) {
        if (apiKey == null || apiKey.isBlank() || otpTemplateId <= 0) {
            log.error("SMS.ir OTP configuration missing (apiKey or otpTemplateId not set)");
            return;
        }
        sendPattern(phoneNumber, otpTemplateId, List.of(
                Map.of("name", "CODE", "value", otpCode)
        ));
    }

    @Async("generalTaskExecutor")
    @Override
    public void sendPasswordResetLink(String phoneNumber, String resetToken) {
        if (apiKey == null || apiKey.isBlank() || resetTemplateId <= 0) {
            log.error("SMS.ir Reset Password configuration missing (apiKey or resetTemplateId not set)");
            return;
        }
        // در الگوی SMS.ir لینک ثابت نوشته می‌شود: https://titipoolgames.ir/reset-password?t=#TOKEN#
        sendPattern(phoneNumber, resetTemplateId, List.of(
                Map.of("name", "TOKEN", "value", resetToken)
        ));
    }

    private void sendPattern(String e164Phone, int templateId, List<Map<String, String>> parameters) {
        try {
            // تبدیل +989123456789 به فرمت 09123456789 مورد انتظار SMS.ir
            String localMobile = e164Phone.startsWith("+98")
                    ? "0" + e164Phone.substring(3)
                    : e164Phone;

            Map<String, Object> body = Map.of(
                    "mobile", localMobile,
                    "templateId", templateId,
                    "parameters", parameters
            );

            String jsonPayload = objectMapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(SMS_IR_VERIFY_ENDPOINT))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("x-api-key", apiKey.trim())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("SMS.ir pattern [{}] dispatched successfully to {}", templateId, maskPhone(localMobile));
            } else {
                log.error("SMS.ir delivery failed [status={}]: {}", response.statusCode(), response.body());
            }
        } catch (Exception e) {
            log.error("Failed to dispatch SMS via SMS.ir: {}", e.getMessage());
        }
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return "***";
        return phone.substring(0, 4) + "***" + phone.substring(phone.length() - 3);
    }
}