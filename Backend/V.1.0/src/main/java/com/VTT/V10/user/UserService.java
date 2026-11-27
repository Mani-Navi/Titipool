package com.VTT.V10.user;

import com.VTT.V10.auth.AuthService;
import com.VTT.V10.auth.JwtService;
import com.VTT.V10.auth.OtpCode;
import com.VTT.V10.auth.OtpSecurityService;
import com.VTT.V10.auth.PhoneNumberUtils;
import com.VTT.V10.auth.dto.AuthResponse;
import com.VTT.V10.auth.dto.UserDto;
import com.VTT.V10.mail.EmailService;
import com.VTT.V10.room.RoomMemberRepository;
import com.VTT.V10.user.dto.ChangeEmailRequest;
import com.VTT.V10.user.dto.ChangePasswordRequest;
import com.VTT.V10.user.dto.UpdateProfileRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private static final String PHONE_CHANGE_TICKET_PURPOSE = "PHONE_CHANGE_AUTH";
    private static final long PHONE_CHANGE_TICKET_EXPIRY_MS = 5 * 60 * 1000L; // 5 minutes

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RoomMemberRepository roomMemberRepository;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final OtpSecurityService otpSecurityService;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Transactional(readOnly = true)
    public UserDto getProfile(String userEmail) {
        User user = getByEmail(userEmail);
        return toDto(user);
    }

    @Transactional
    public UserDto updateProfile(String userEmail, UpdateProfileRequest request) {
        User user = getByEmail(userEmail);

        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            String trimmedUsername = request.getUsername().trim();
            if (!trimmedUsername.equalsIgnoreCase(user.getUsername())) {
                Optional<User> existingUser = userRepository.findByUsername(trimmedUsername);
                if (existingUser.isPresent() && !existingUser.get().getId().equals(user.getId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "این نام کاربری قبلاً انتخاب شده است");
                }
                user.setUsername(trimmedUsername);
            }
        }

        if (request.getAvatarUrl() != null && !request.getAvatarUrl().isBlank()) {
            user.setAvatarUrl(request.getAvatarUrl().trim());
        }

        user = userRepository.save(user);
        return toDto(user);
    }

    @Transactional
    public UserDto changePassword(String userEmail, ChangePasswordRequest request) {
        User user = getByEmail(userEmail);
        boolean alreadyHasPassword = AuthService.hasUsablePassword(user);

        if (alreadyHasPassword) {
            if (request.getCurrentPassword() == null || request.getCurrentPassword().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "وارد کردن رمز عبور فعلی الزامی است");
            }
            if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "رمز عبور فعلی اشتباه است");
            }
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        user = userRepository.save(user);
        return toDto(user);
    }

    @Transactional
    public AuthResponse changeEmail(String userEmail, ChangeEmailRequest request) {
        User user = getByEmail(userEmail);

        if (!AuthService.hasUsablePassword(user)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "لطفاً ابتدا از تب «امنیت و پسورد» برای حساب خود یک رمز عبور تعیین کنید"
            );
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "رمز عبور نادرست است");
        }

        String targetEmail = request.getNewEmail().trim().toLowerCase();
        AuthService.validateRealEmail(targetEmail);

        if (targetEmail.equalsIgnoreCase(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ایمیل جدید با ایمیل فعلی یکسان است");
        }

        if (userRepository.existsByEmail(targetEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این ایمیل قبلاً ثبت شده است");
        }

        user.setEmail(targetEmail);
        user.setEmailVerified(false);
        user.setVerificationCode(null);
        user.setVerificationExpiry(null);
        user = userRepository.save(user);

        String newToken = jwtService.generateToken(user);
        UserDto userDto = toDto(user);

        return AuthResponse.builder()
                .token(newToken)
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .user(userDto)
                .build();
    }

    // ==================== ۱. تایید اولیه شماره موبایل (برای کاربران بدون شماره) ====================

    @Transactional
    public Map<String, Object> sendInitialPhoneVerificationOtp(String userEmail, String rawPhone, String clientIp) {
        User user = getByEmail(userEmail);
        if (user.isPhoneVerified() && user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "شماره موبایل شما قبلاً تایید شده است. برای تغییر شماره از بخش تغییر شماره استفاده کنید"
            );
        }

        String e164Phone = PhoneNumberUtils.normalizeIranMobile(rawPhone);
        Optional<User> existing = userRepository.findByPhoneNumber(e164Phone);
        if (existing.isPresent() && !existing.get().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این شماره موبایل قبلاً روی حساب دیگری ثبت شده است");
        }

        otpSecurityService.issueAndSendOtp(e164Phone, OtpCode.OtpPurpose.VERIFY_PHONE, user, clientIp);

        return Map.of(
                "message", "کد تایید ۶ رقمی به شماره موبایل شما ارسال شد",
                "maskedPhone", PhoneNumberUtils.maskPhone(e164Phone),
                "cooldownSeconds", OtpSecurityService.OTP_COOLDOWN_SECONDS
        );
    }

    @Transactional
    public UserDto verifyInitialPhoneOtp(String userEmail, String rawPhone, String code) {
        User user = getByEmail(userEmail);
        String e164Phone = PhoneNumberUtils.normalizeIranMobile(rawPhone);

        Optional<User> existing = userRepository.findByPhoneNumber(e164Phone);
        if (existing.isPresent() && !existing.get().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این شماره موبایل قبلاً روی حساب دیگری ثبت شده است");
        }

        otpSecurityService.verifyAndConsumeOtp(e164Phone, OtpCode.OtpPurpose.VERIFY_PHONE, code);

        user.setPhoneNumber(e164Phone);
        user.setPhoneVerified(true);
        user = userRepository.save(user);

        log.info("Phone number verified for user {}: {}", user.getId(), PhoneNumberUtils.maskPhone(e164Phone));
        return toDto(user);
    }

    // ==================== ۲. تغییر ۲ مرحله‌ای و امن شماره موبایل ====================

    /**
     * Step 1-A: Sends OTP to the user's CURRENT verified phone number to prove ownership.
     */
    @Transactional
    public Map<String, Object> sendOldPhoneChangeOtp(String userEmail, String clientIp) {
        User user = getByEmail(userEmail);
        if (!user.isPhoneVerified() || user.getPhoneNumber() == null || user.getPhoneNumber().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ابتدا باید یک شماره موبایل روی حساب خود ثبت و تایید کنید");
        }

        otpSecurityService.issueAndSendOtp(user.getPhoneNumber(), OtpCode.OtpPurpose.CHANGE_PHONE_OLD, user, clientIp);

        return Map.of(
                "message", "کد تایید ۶ رقمی به شماره فعلی شما ارسال شد",
                "maskedPhone", PhoneNumberUtils.maskPhone(user.getPhoneNumber()),
                "cooldownSeconds", OtpSecurityService.OTP_COOLDOWN_SECONDS
        );
    }

    /**
     * Step 1-B: Verifies OTP on current phone and issues a 5-minute signed ticket allowing new phone entry.
     */
    @Transactional
    public Map<String, Object> verifyOldPhoneChangeOtp(String userEmail, String code) {
        User user = getByEmail(userEmail);
        if (!user.isPhoneVerified() || user.getPhoneNumber() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "شماره فعلی معتبری یافت نشد");
        }

        otpSecurityService.verifyAndConsumeOtp(user.getPhoneNumber(), OtpCode.OtpPurpose.CHANGE_PHONE_OLD, code);

        String changeTicket = jwtService.generatePurposeTicket(
                user.getId().toString(),
                PHONE_CHANGE_TICKET_PURPOSE,
                PHONE_CHANGE_TICKET_EXPIRY_MS
        );

        return Map.of(
                "phoneChangeTicket", changeTicket,
                "message", "شماره فعلی تایید شد. اکنون شماره موبایل جدید را وارد کنید"
        );
    }

    /**
     * Step 2-A: Validates change ticket and sends OTP to the NEW phone number.
     */
    @Transactional
    public Map<String, Object> sendNewPhoneChangeOtp(String userEmail, String phoneChangeTicket, String rawNewPhone, String clientIp) {
        User user = getByEmail(userEmail);
        validatePhoneChangeTicket(phoneChangeTicket, user);

        String newE164 = PhoneNumberUtils.normalizeIranMobile(rawNewPhone);
        if (newE164.equals(user.getPhoneNumber())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "شماره جدید با شماره فعلی یکسان است");
        }

        if (userRepository.existsByPhoneNumber(newE164)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این شماره موبایل قبلاً روی حساب دیگری ثبت شده است");
        }

        otpSecurityService.issueAndSendOtp(newE164, OtpCode.OtpPurpose.CHANGE_PHONE_NEW, user, clientIp);

        return Map.of(
                "message", "کد تایید ۶ رقمی به شماره موبایل جدید ارسال شد",
                "maskedPhone", PhoneNumberUtils.maskPhone(newE164),
                "cooldownSeconds", OtpSecurityService.OTP_COOLDOWN_SECONDS
        );
    }

    /**
     * Step 2-B: Validates change ticket + new phone OTP and permanently updates the user's phone number.
     */
    @Transactional
    public UserDto verifyNewPhoneChangeOtp(String userEmail, String phoneChangeTicket, String rawNewPhone, String code) {
        User user = getByEmail(userEmail);
        validatePhoneChangeTicket(phoneChangeTicket, user);

        String newE164 = PhoneNumberUtils.normalizeIranMobile(rawNewPhone);
        if (userRepository.existsByPhoneNumber(newE164)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "این شماره موبایل قبلاً روی حساب دیگری ثبت شده است");
        }

        otpSecurityService.verifyAndConsumeOtp(newE164, OtpCode.OtpPurpose.CHANGE_PHONE_NEW, code);

        user.setPhoneNumber(newE164);
        user.setPhoneVerified(true);
        user = userRepository.save(user);

        log.info("Phone number changed successfully for user {} to {}", user.getId(), PhoneNumberUtils.maskPhone(newE164));
        return toDto(user);
    }

    private void validatePhoneChangeTicket(String ticket, User user) {
        String subjectUserId = jwtService.validatePurposeTicket(ticket, PHONE_CHANGE_TICKET_PURPOSE);
        if (subjectUserId == null || !subjectUserId.equals(user.getId().toString())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "مهلت تایید مرحله اول تمام شده است. لطفاً مجدداً کد تایید شماره فعلی را دریافت کنید"
            );
        }
    }

    // ==================== متدهای قدیمی تایید ایمیل (حفظ سازگاری) ====================

    @Transactional
    public void sendVerificationCode(String userEmail) {
        User user = getByEmail(userEmail);

        if (user.getVerificationExpiry() != null &&
                LocalDateTime.now().isBefore(user.getVerificationExpiry().minusSeconds(60))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "لطفاً پیش از درخواست مجدد یک دقیقه صبر کنید");
        }

        int randomInt = SECURE_RANDOM.nextInt(1_000_000);
        String code = String.format("%06d", randomInt);

        user.setVerificationCode(code);
        user.setVerificationExpiry(LocalDateTime.now().plusMinutes(2));
        userRepository.save(user);

        emailService.sendOtpCode(user.getEmail(), code);
    }

    @Transactional
    public UserDto verifyCode(String userEmail, String code) {
        User user = getByEmail(userEmail);

        if (user.getVerificationCode() == null || user.getVerificationExpiry() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد تاییدی ارسال نشده است");
        }

        if (LocalDateTime.now().isAfter(user.getVerificationExpiry())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد تایید منقضی شده است");
        }

        if (!user.getVerificationCode().equals(code.trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "کد وارد شده اشتباه است");
        }

        user.setEmailVerified(true);
        user.setVerificationCode(null);
        user.setVerificationExpiry(null);
        user = userRepository.save(user);

        return toDto(user);
    }

    @Transactional(readOnly = true)
    public User getByEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ایمیل نامعتبر است");
        }
        return userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "کاربر یافت نشد"));
    }

    private UserDto toDto(User user) {
        long rooms = roomMemberRepository.countByUserId(user.getId());
        String publicEmail = PhoneNumberUtils.isInternalPhoneEmail(user.getEmail()) ? null : user.getEmail();

        return UserDto.builder()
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
    }
}