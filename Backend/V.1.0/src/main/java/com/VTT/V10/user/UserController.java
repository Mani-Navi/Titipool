package com.VTT.V10.user;

import com.VTT.V10.auth.dto.AuthResponse;
import com.VTT.V10.auth.dto.UserDto;
import com.VTT.V10.user.dto.ChangeEmailRequest;
import com.VTT.V10.user.dto.ChangePasswordRequest;
import com.VTT.V10.user.dto.UpdateProfileRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/profile")
    public ResponseEntity<UserDto> getProfile(Authentication auth) {
        validateAuth(auth);
        return ResponseEntity.ok(userService.getProfile(auth.getName()));
    }

    @PutMapping("/profile")
    public ResponseEntity<UserDto> updateProfile(
            Authentication auth,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        validateAuth(auth);
        return ResponseEntity.ok(userService.updateProfile(auth.getName(), request));
    }

    @PostMapping("/change-password")
    public ResponseEntity<UserDto> changePassword(
            Authentication auth,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        validateAuth(auth);
        return ResponseEntity.ok(userService.changePassword(auth.getName(), request));
    }

    @PostMapping("/change-email")
    public ResponseEntity<AuthResponse> changeEmail(
            Authentication auth,
            @Valid @RequestBody ChangeEmailRequest request
    ) {
        validateAuth(auth);
        return ResponseEntity.ok(userService.changeEmail(auth.getName(), request));
    }

    // ==================== تایید اولیه شماره موبایل ====================

    @PostMapping("/phone/send-otp")
    public ResponseEntity<Map<String, Object>> sendInitialPhoneOtp(
            Authentication auth,
            @RequestBody Map<String, String> body,
            HttpServletRequest request
    ) {
        validateAuth(auth);
        String phone = body != null ? body.get("phoneNumber") : null;
        return ResponseEntity.ok(userService.sendInitialPhoneVerificationOtp(auth.getName(), phone, extractClientIp(request)));
    }

    @PostMapping("/phone/verify-otp")
    public ResponseEntity<UserDto> verifyInitialPhoneOtp(
            Authentication auth,
            @RequestBody Map<String, String> body
    ) {
        validateAuth(auth);
        String phone = body != null ? body.get("phoneNumber") : null;
        String code = body != null ? body.get("code") : null;
        return ResponseEntity.ok(userService.verifyInitialPhoneOtp(auth.getName(), phone, code));
    }

    // ==================== تغییر ۲ مرحله‌ای شماره موبایل ====================

    @PostMapping("/phone/change/send-old-otp")
    public ResponseEntity<Map<String, Object>> sendOldPhoneChangeOtp(
            Authentication auth,
            HttpServletRequest request
    ) {
        validateAuth(auth);
        return ResponseEntity.ok(userService.sendOldPhoneChangeOtp(auth.getName(), extractClientIp(request)));
    }

    @PostMapping("/phone/change/verify-old-otp")
    public ResponseEntity<Map<String, Object>> verifyOldPhoneChangeOtp(
            Authentication auth,
            @RequestBody Map<String, String> body
    ) {
        validateAuth(auth);
        String code = body != null ? body.get("code") : null;
        return ResponseEntity.ok(userService.verifyOldPhoneChangeOtp(auth.getName(), code));
    }

    @PostMapping("/phone/change/send-new-otp")
    public ResponseEntity<Map<String, Object>> sendNewPhoneChangeOtp(
            Authentication auth,
            @RequestBody Map<String, String> body,
            HttpServletRequest request
    ) {
        validateAuth(auth);
        String ticket = body != null ? body.get("phoneChangeTicket") : null;
        String newPhone = body != null ? body.get("newPhoneNumber") : null;
        return ResponseEntity.ok(userService.sendNewPhoneChangeOtp(auth.getName(), ticket, newPhone, extractClientIp(request)));
    }

    @PostMapping("/phone/change/verify-new-otp")
    public ResponseEntity<UserDto> verifyNewPhoneChangeOtp(
            Authentication auth,
            @RequestBody Map<String, String> body
    ) {
        validateAuth(auth);
        String ticket = body != null ? body.get("phoneChangeTicket") : null;
        String newPhone = body != null ? body.get("newPhoneNumber") : null;
        String code = body != null ? body.get("code") : null;
        return ResponseEntity.ok(userService.verifyNewPhoneChangeOtp(auth.getName(), ticket, newPhone, code));
    }

    @PostMapping("/send-verification-code")
    public ResponseEntity<Void> sendVerificationCode(Authentication auth) {
        validateAuth(auth);
        userService.sendVerificationCode(auth.getName());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/verify-code")
    public ResponseEntity<UserDto> verifyCode(
            Authentication auth,
            @RequestBody Map<String, String> body
    ) {
        validateAuth(auth);
        if (body == null || !body.containsKey("code") || body.get("code") == null || body.get("code").isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد تایید الزامی است");
        }
        return ResponseEntity.ok(userService.verifyCode(auth.getName(), body.get("code").trim()));
    }

    private void validateAuth(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "دسترسی غیرمجاز");
        }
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