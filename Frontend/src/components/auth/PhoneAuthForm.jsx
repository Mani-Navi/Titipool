import React, { useState, useEffect } from "react";
import { Smartphone, ArrowRight, CheckCircle2, AlertCircle, Timer, UserCheck } from "lucide-react";
import { Button } from "../ui/Button.jsx";
import { Input } from "../ui/Input.jsx";
import { authApi } from "../../api/auth.api";
import { useAuthStore } from "../../stores/auth.store";

const toEnglishDigits = (str = "") =>
    String(str)
        .replace(/[۰-۹]/g, (d) => String("۰۱۲۳۴۵۶۷۸۹".indexOf(d)))
        .replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d)));

export const PhoneAuthForm = ({ onSuccess }) => {
    const setAuth = useAuthStore((state) => state.setAuth);

    // مراحل: "phone" | "otp" | "username"
    const [step, setStep] = useState("phone");
    const [phoneNumber, setPhoneNumber] = useState("");
    const [maskedPhone, setMaskedPhone] = useState("");
    const [otpCode, setOtpCode] = useState("");
    const [registrationTicket, setRegistrationTicket] = useState("");
    const [username, setUsername] = useState("");
    const [acceptTerms, setAcceptTerms] = useState(false);

    const [timer, setTimer] = useState(0);
    const [isLoading, setIsLoading] = useState(false);
    const [error, setError] = useState("");

    useEffect(() => {
        if (timer <= 0) return;
        const interval = setInterval(() => setTimer((t) => Math.max(0, t - 1)), 1000);
        return () => clearInterval(interval);
    }, [timer]);

    const getErr = (err, fallback) =>
        err?.response?.data?.error || err?.response?.data?.message || fallback;

    const handleSendOtp = async (e) => {
        e?.preventDefault?.();
        setError("");
        const cleanPhone = toEnglishDigits(phoneNumber).replace(/\s+/g, "");
        if (!/^09\d{9}$/.test(cleanPhone)) {
            setError("لطفاً شماره موبایل معتبر ۱۱ رقمی وارد کنید (مثلاً 09123456789)");
            return;
        }

        try {
            setIsLoading(true);
            const res = await authApi.sendPhoneOtp(cleanPhone);
            setMaskedPhone(res.maskedPhone || cleanPhone);
            setTimer(res.cooldownSeconds || 120);
            setOtpCode("");
            setStep("otp");
        } catch (err) {
            setError(getErr(err, "خطا در ارسال کد تایید پیامکی."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleVerifyOtp = async (e) => {
        e.preventDefault();
        setError("");
        const cleanCode = toEnglishDigits(otpCode).replace(/\D/g, "");
        if (cleanCode.length !== 6) {
            setError("لطفاً کد تایید ۶ رقمی را به صورت کامل وارد کنید.");
            return;
        }

        try {
            setIsLoading(true);
            const cleanPhone = toEnglishDigits(phoneNumber).replace(/\s+/g, "");
            const res = await authApi.verifyPhoneOtp(cleanPhone, cleanCode);

            if (res.needsRegistration) {
                setRegistrationTicket(res.registrationTicket);
                setStep("username");
            } else if (res.auth?.token) {
                setAuth(res.auth.user, res.auth.token);
                onSuccess?.();
            }
        } catch (err) {
            setError(getErr(err, "کد وارد شده اشتباه یا منقضی است."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleCompleteRegistration = async (e) => {
        e.preventDefault();
        setError("");
        const cleanUsername = username.trim();
        if (!/^[a-zA-Z0-9_]{3,50}$/.test(cleanUsername)) {
            setError("نام کاربری باید بین ۳ تا ۵۰ کاراکتر و فقط شامل حروف انگلیسی، عدد و _ باشد.");
            return;
        }
        if (!acceptTerms) {
            setError("پذیرش قوانین و سیاست حریم خصوصی الزامی است.");
            return;
        }

        try {
            setIsLoading(true);
            const res = await authApi.completePhoneRegister(registrationTicket, cleanUsername);
            setAuth(res.user, res.token);
            onSuccess?.();
        } catch (err) {
            setError(getErr(err, "خطا در تکمیل ثبت‌نام."));
        } finally {
            setIsLoading(false);
        }
    };

    return (
        <div className="space-y-3.5 text-right w-full" dir="rtl">
            {error && (
                <div
                    role="alert"
                    className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-400 text-xs font-semibold flex items-center gap-2 animate-shake-subtle"
                >
                    <AlertCircle className="w-4 h-4 shrink-0" />
                    <span>{error}</span>
                </div>
            )}

            {step === "phone" && (
                <form onSubmit={handleSendOtp} className="space-y-3.5" noValidate>
                    <Input
                        label="شماره موبایل (ایران)"
                        type="tel"
                        dir="ltr"
                        inputMode="tel"
                        placeholder="09123456789"
                        maxLength={11}
                        value={phoneNumber}
                        onChange={(e) => setPhoneNumber(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 11))}
                        disabled={isLoading}
                        className="h-11 sm:h-10 text-sm text-center font-mono tracking-widest font-bold"
                    />

                    <p className="text-[11px] text-zinc-400 leading-relaxed">
                        کد تایید یک‌بارمصرف ۶ رقمی به این شماره پیامک می‌شود. در صورت نداشتن حساب، ثبت‌نام شما در همین مرحله انجام خواهد شد.
                    </p>

                    <Button
                        type="submit"
                        variant="amber"
                        isLoading={isLoading}
                        className="w-full font-bold h-11 text-xs sm:text-sm shadow-md shadow-amber-500/15"
                    >
                        <Smartphone className="w-4 h-4 ml-1.5" />
                        <span>ارسال کد تایید پیامکی</span>
                    </Button>
                </form>
            )}

            {step === "otp" && (
                <form onSubmit={handleVerifyOtp} className="space-y-3.5" noValidate>
                    <div className="flex items-center justify-between text-xs bg-zinc-900/80 border border-zinc-800 rounded-xl px-3 py-2">
                        <span className="text-zinc-300">
                            کد به <strong dir="ltr" className="text-amber-400 font-mono">{maskedPhone}</strong> ارسال شد
                        </span>
                        <button
                            type="button"
                            onClick={() => {
                                setStep("phone");
                                setError("");
                            }}
                            className="text-[11px] text-amber-400 hover:underline flex items-center gap-1 cursor-pointer font-bold"
                        >
                            <ArrowRight className="w-3 h-3" />
                            ویرایش شماره
                        </button>
                    </div>

                    <Input
                        label="کد تایید ۶ رقمی"
                        type="text"
                        dir="ltr"
                        inputMode="numeric"
                        autoComplete="one-time-code"
                        maxLength={6}
                        placeholder="• • • • • •"
                        value={otpCode}
                        onChange={(e) => setOtpCode(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 6))}
                        disabled={isLoading}
                        className="h-12 text-lg text-center font-mono tracking-[0.5em] font-black text-amber-300"
                    />

                    <div className="flex items-center justify-between text-[11px] text-zinc-400 px-1">
                        {timer > 0 ? (
                            <span className="flex items-center gap-1 text-amber-400 font-mono">
                                <Timer className="w-3.5 h-3.5" />
                                {Math.floor(timer / 60)}:{String(timer % 60).padStart(2, "0")} تا ارسال مجدد
                            </span>
                        ) : (
                            <button
                                type="button"
                                onClick={handleSendOtp}
                                disabled={isLoading}
                                className="text-amber-400 hover:underline font-bold cursor-pointer"
                            >
                                ارسال مجدد کد تایید
                            </button>
                        )}
                    </div>

                    <Button
                        type="submit"
                        variant="amber"
                        isLoading={isLoading}
                        className="w-full font-bold h-11 text-xs sm:text-sm"
                    >
                        <CheckCircle2 className="w-4 h-4 ml-1.5" />
                        <span>تایید کد و ورود</span>
                    </Button>
                </form>
            )}

            {step === "username" && (
                <form onSubmit={handleCompleteRegistration} className="space-y-3.5" noValidate>
                    <div className="p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-300 text-xs font-medium">
                        شماره موبایل شما تایید شد! برای ساخت حساب، یک نام کاربری انگلیسی انتخاب کنید.
                    </div>

                    <Input
                        label="نام کاربری نمایشی (Username)"
                        dir="ltr"
                        placeholder="dungeon_master"
                        value={username}
                        onChange={(e) => setUsername(e.target.value)}
                        disabled={isLoading}
                        className="h-10 text-sm text-left font-mono"
                    />

                    <label className="flex items-start gap-2 text-xs text-zinc-300 cursor-pointer select-none">
                        <input
                            type="checkbox"
                            checked={acceptTerms}
                            onChange={(e) => setAcceptTerms(e.target.checked)}
                            className="mt-0.5 w-4 h-4 rounded accent-amber-500 cursor-pointer"
                        />
                        <span>
                            <a href="/terms-of-service" target="_blank" rel="noreferrer" className="text-amber-400 hover:underline">
                                قوانین و شرایط
                            </a>{" "}
                            و{" "}
                            <a href="/privacy-policy" target="_blank" rel="noreferrer" className="text-amber-400 hover:underline">
                                سیاست حریم خصوصی
                            </a>{" "}
                            را می‌پذیرم.
                        </span>
                    </label>

                    <Button
                        type="submit"
                        variant="amber"
                        isLoading={isLoading}
                        className="w-full font-bold h-11 text-xs sm:text-sm"
                    >
                        <UserCheck className="w-4 h-4 ml-1.5" />
                        <span>ساخت حساب و ورود به میز بازی</span>
                    </Button>
                </form>
            )}
        </div>
    );
};

export default PhoneAuthForm;