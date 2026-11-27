package com.VTT.V10.auth;

import com.VTT.V10.auth.dto.AuthResponse;
import com.VTT.V10.auth.dto.UserDto;
import com.VTT.V10.room.RoomMemberRepository;
import com.VTT.V10.user.User;
import com.VTT.V10.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Passwordless SMS authentication & registration workflow using OTP verification
 * and short-lived signed registration tickets.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PhoneAuthService {

    private static final String REG_TICKET_PURPOSE = "PHONE_REGISTRATION";
    private static final long REG_TICKET_EXPIRY_MS = 5 * 60 * 1000L; // 5 minutes
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,50}$");

    private final OtpSecurityService otpSecurityService;
    private final UserRepository userRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final JwtService jwtService;

    @Transactional
    public Map<String, Object> sendLoginOrRegisterOtp(String rawPhone, String clientIp) {
        String e164Phone = PhoneNumberUtils.normalizeIranMobile(rawPhone);
        otpSecurityService.issueAndSendOtp(e164Phone, OtpCode.OtpPurpose.LOGIN_REGISTER, null, clientIp);

        return Map.of(
                "message", "کد تایید ۶ رقمی به شماره موبایل شما ارسال شد",
                "maskedPhone", PhoneNumberUtils.maskPhone(e164Phone),
                "cooldownSeconds", OtpSecurityService.OTP_COOLDOWN_SECONDS
        );
    }

    @Transactional
    public Map<String, Object> verifyLoginOrRegisterOtp(String rawPhone, String code) {
        String e164Phone = PhoneNumberUtils.normalizeIranMobile(rawPhone);
        otpSecurityService.verifyAndConsumeOtp(e164Phone, OtpCode.OtpPurpose.LOGIN_REGISTER, code);

        Optional<User> existingUserOpt = userRepository.findByPhoneNumber(e164Phone);
        if (existingUserOpt.isPresent()) {
            User user = existingUserOpt.get();
            if (!user.isPhoneVerified()) {
                user.setPhoneVerified(true);
                user = userRepository.save(user);
            }
            AuthResponse authResponse = buildAuthResponse(user);
            return Map.of(
                    "needsRegistration", false,
                    "auth", authResponse
            );
        }

        // کاربر جدید است -> صدور تیکت ۵ دقیقه‌ای برای انتخاب نام کاربری
        String registrationTicket = jwtService.generatePurposeTicket(e164Phone, REG_TICKET_PURPOSE, REG_TICKET_EXPIRY_MS);
        return Map.of(
                "needsRegistration", true,
                "registrationTicket", registrationTicket,
                "maskedPhone", PhoneNumberUtils.maskPhone(e164Phone)
        );
    }

    @Transactional
    public AuthResponse completePhoneRegistration(String registrationTicket, String rawUsername) {
        String verifiedPhone = jwtService.validatePurposeTicket(registrationTicket, REG_TICKET_PURPOSE);
        if (verifiedPhone == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "زمان تکمیل ثبت‌نام به پایان رسیده است. لطفاً مجدداً کد تایید دریافت کنید"
            );
        }

        if (userRepository.existsByPhoneNumber(verifiedPhone)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این شماره موبایل قبلاً ثبت شده است");
        }

        String username = rawUsername != null ? rawUsername.trim() : "";
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "نام کاربری باید بین ۳ تا ۵۰ کاراکتر و شامل حروف انگلیسی، عدد یا زیرخط (_) باشد"
            );
        }

        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این نام کاربری قبلاً انتخاب شده است");
        }

        User newUser = User.builder()
                .username(username)
                .email(PhoneNumberUtils.toInternalPhoneEmail(verifiedPhone))
                .phoneNumber(verifiedPhone)
                .isPhoneVerified(true)
                .isEmailVerified(false)
                .isPremium(false)
                .password(AuthService.OAUTH_NO_PASSWORD_MARKER)
                .build();

        newUser = userRepository.save(newUser);
        log.info("New passwordless phone account created: username=[{}], phone=[{}]",
                username, PhoneNumberUtils.maskPhone(verifiedPhone));

        return buildAuthResponse(newUser);
    }

    public AuthResponse buildAuthResponse(User user) {
        String token = jwtService.generateToken(user);
        long rooms = roomMemberRepository.countByUserId(user.getId());
        String publicEmail = PhoneNumberUtils.isInternalPhoneEmail(user.getEmail()) ? null : user.getEmail();

        UserDto userDto = UserDto.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(publicEmail)
                .phoneNumber(user.getPhoneNumber())
                .avatarUrl(user.getAvatarUrl())
                .isEmailVerified(user.isEmailVerified())
                .isPhoneVerified(user.isPhoneVerified())
                .isPremium(user.isPremium())
                .hasPassword(AuthService.hasUsablePassword(user))
                .hasGoogle(user.getGoogleId() != null && !user.getGoogleId().isBlank())
                .roomsCount(rooms)
                .createdAt(user.getCreatedAt())
                .build();

        return AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .username(user.getUsername())
                .email(publicEmail)
                .user(userDto)
                .build();
    }
}