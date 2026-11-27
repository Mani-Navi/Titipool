package com.VTT.V10.auth;

import com.VTT.V10.auth.dto.AuthResponse;
import com.VTT.V10.auth.dto.GoogleAuthRequest;
import com.VTT.V10.auth.dto.LoginRequest;
import com.VTT.V10.auth.dto.RegisterRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String REFRESH_COOKIE_NAME = "refreshToken";

    private final AuthService authService;
    private final PhoneAuthService phoneAuthService;
    private final PasswordResetService passwordResetService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        AuthResponse response = authService.register(request);
        attachRefreshCookie(httpRequest, httpResponse, response.getUser().getId().toString(), response.getEmail());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        AuthResponse response = authService.login(request);
        attachRefreshCookie(httpRequest, httpResponse, response.getUser().getId().toString(), response.getEmail());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/google")
    public ResponseEntity<AuthResponse> loginWithGoogle(
            @Valid @RequestBody GoogleAuthRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        AuthResponse response = authService.loginWithGoogle(request);
        attachRefreshCookie(httpRequest, httpResponse, response.getUser().getId().toString(), response.getEmail());
        return ResponseEntity.ok(response);
    }

    // ==================== ورود و ثبت‌نام با شماره موبایل ====================

    @PostMapping("/phone/send-otp")
    public ResponseEntity<Map<String, Object>> sendPhoneOtp(
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest
    ) {
        String phone = body != null ? body.get("phoneNumber") : null;
        return ResponseEntity.ok(phoneAuthService.sendLoginOrRegisterOtp(phone, extractClientIp(httpRequest)));
    }

    @PostMapping("/phone/verify-otp")
    public ResponseEntity<Map<String, Object>> verifyPhoneOtp(
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String phone = body != null ? body.get("phoneNumber") : null;
        String code = body != null ? body.get("code") : null;
        Map<String, Object> result = phoneAuthService.verifyLoginOrRegisterOtp(phone, code);

        if (Boolean.FALSE.equals(result.get("needsRegistration")) && result.get("auth") instanceof AuthResponse auth) {
            attachRefreshCookieByUserId(httpRequest, httpResponse, auth.getUserId());
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/phone/complete-register")
    public ResponseEntity<AuthResponse> completePhoneRegister(
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String ticket = body != null ? body.get("registrationTicket") : null;
        String username = body != null ? body.get("username") : null;
        AuthResponse response = phoneAuthService.completePhoneRegistration(ticket, username);
        attachRefreshCookieByUserId(httpRequest, httpResponse, response.getUserId());
        return ResponseEntity.ok(response);
    }

    // ==================== فراموشی رمز عبور با لینک یک‌بارمصرف پیامکی ====================

    @PostMapping("/password/forgot")
    public ResponseEntity<Map<String, Object>> forgotPassword(
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest
    ) {
        String identifier = body != null ? body.get("identifier") : null;
        return ResponseEntity.ok(passwordResetService.requestPasswordReset(identifier, extractClientIp(httpRequest)));
    }

    @GetMapping("/password/validate-token")
    public ResponseEntity<Map<String, Object>> validateResetToken(@RequestParam("token") String token) {
        return ResponseEntity.ok(passwordResetService.validateResetToken(token));
    }

    @PostMapping("/password/reset")
    public ResponseEntity<Map<String, Object>> resetPassword(@RequestBody Map<String, String> body) {
        String token = body != null ? body.get("token") : null;
        String newPassword = body != null ? body.get("newPassword") : null;
        return ResponseEntity.ok(passwordResetService.confirmPasswordReset(token, newPassword));
    }

    // ==================== رفرش توکن و خروج ====================

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refreshToken(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshCookie,
            @RequestHeader(name = "Authorization", required = false) String authHeader,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String tokenToRefresh = refreshCookie;
        if ((tokenToRefresh == null || tokenToRefresh.isBlank()) && authHeader != null && authHeader.startsWith("Bearer ")) {
            tokenToRefresh = authHeader.substring(7);
        }

        AuthResponse response = authService.refreshAccessToken(tokenToRefresh);
        attachRefreshCookieByUserId(httpRequest, httpResponse, response.getUserId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        boolean isSecure = isSecureRequest(httpRequest);
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(isSecure)
                .path("/")
                .maxAge(0)
                .sameSite(isSecure ? "None" : "Lax")
                .build();
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ResponseEntity.ok().build();
    }

    private void attachRefreshCookie(HttpServletRequest httpRequest, HttpServletResponse httpResponse, String userId, String email) {
        String refreshToken = email != null && !email.isBlank()
                ? authService.createRefreshTokenForEmail(email)
                : "";
        if (refreshToken != null && !refreshToken.isBlank()) {
            writeRefreshCookie(httpRequest, httpResponse, refreshToken);
        }
    }

    private void attachRefreshCookieByUserId(HttpServletRequest httpRequest, HttpServletResponse httpResponse, java.util.UUID userId) {
        String refreshToken = authService.createRefreshTokenForUserId(userId);
        if (refreshToken != null && !refreshToken.isBlank()) {
            writeRefreshCookie(httpRequest, httpResponse, refreshToken);
        }
    }

    private void writeRefreshCookie(HttpServletRequest httpRequest, HttpServletResponse httpResponse, String refreshToken) {
        boolean isSecure = isSecureRequest(httpRequest);
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(isSecure)
                .path("/")
                .maxAge(authService.getRefreshMaxAgeSeconds())
                .sameSite(isSecure ? "None" : "Lax")
                .build();
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private boolean isSecureRequest(HttpServletRequest request) {
        String proto = request.getHeader("X-Forwarded-Proto");
        return request.isSecure() || "https".equalsIgnoreCase(proto);
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int idx = xff.indexOf(',');
            return (idx > 0 ? xff.substring(0, idx) : xff).trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        return (realIp != null && !realIp.isBlank()) ? realIp.trim() : request.getRemoteAddr();
    }
}