import React, { useState, useEffect, memo } from "react";
import { Smartphone, ShieldCheck, AlertCircle, Timer, ArrowRight, CheckCircle2 } from "lucide-react";
import { Modal } from "../ui/Modal.jsx";
import { Button } from "../ui/Button.jsx";
import { Input } from "../ui/Input.jsx";
import { userApi } from "../../api/user.api";
import { useAuthStore } from "../../stores/auth.store";
import { toast } from "../../stores/toast.store";

const toEnglishDigits = (str = "") =>
    String(str)
        .replace(/[۰-۹]/g, (d) => String("۰۱۲۳۴۵۶۷۸۹".indexOf(d)))
        .replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d)));

export const PhoneVerifyGateModal = memo(({ isOpen, onClose, onVerified }) => {
    const updateUser = useAuthStore((state) => state.updateUser);

    const [step, setStep] = useState("phone"); // "phone" | "otp"
    const [phoneNumber, setPhoneNumber] = useState("");
    const [maskedPhone, setMaskedPhone] = useState("");
    const [code, setCode] = useState("");
    const [timer, setTimer] = useState(0);
    const [isLoading, setIsLoading] = useState(false);
    const [error, setError] = useState("");

    useEffect(() => {
        if (isOpen) {
            setStep("phone");
            setCode("");
            setError("");
        }
    }, [isOpen]);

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
            const res = await userApi.sendInitialPhoneOtp(cleanPhone);
            setMaskedPhone(res.maskedPhone || cleanPhone);
            setTimer(res.cooldownSeconds || 120);
            setCode("");
            setStep("otp");
        } catch (err) {
            setError(getErr(err, "خطا در ارسال کد تایید."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleVerifyOtp = async (e) => {
        e.preventDefault();
        setError("");
        const cleanCode = toEnglishDigits(code).replace(/\D/g, "");
        if (cleanCode.length !== 6) {
            setError("لطفاً کد ۶ رقمی را کامل وارد کنید.");
            return;
        }

        try {
            setIsLoading(true);
            const cleanPhone = toEnglishDigits(phoneNumber).replace(/\s+/g, "");
            const updatedUser = await userApi.verifyInitialPhoneOtp(cleanPhone, cleanCode);
            updateUser(updatedUser);
            toast.success("شماره موبایل شما با موفقیت تایید شد!", "تایید هویت");
            onClose();
            onVerified?.();
        } catch (err) {
            setError(getErr(err, "کد وارد شده اشتباه یا منقضی است."));
        } finally {
            setIsLoading(false);
        }
    };

    return (
        <Modal
            isOpen={isOpen}
            onClose={onClose}
            title="Phone Verification Required"
            titleFa="تایید شماره موبایل برای دسترسی به میزهای بازی"
            maxWidth="sm"
        >
            <div className="space-y-4 font-fa text-right" dir="rtl">
                <div className="p-3.5 rounded-2xl bg-amber-500/10 border border-amber-500/30 text-amber-200 text-xs leading-relaxed flex items-start gap-2.5">
                    <ShieldCheck className="w-5 h-5 text-amber-400 shrink-0 mt-0.5" />
                    <div>
                        برای افزایش امنیت اتاق‌ها و امکان بازیابی رمز عبور، پیش از <strong>ساخت اتاق</strong> یا <strong>ورود به میز بازی</strong>، تایید شماره موبایل الزامی است.
                    </div>
                </div>

                {error && (
                    <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-400 text-xs font-semibold flex items-center gap-2 animate-shake-subtle">
                        <AlertCircle className="w-4 h-4 shrink-0" />
                        <span>{error}</span>
                    </div>
                )}

                {step === "phone" ? (
                    <form onSubmit={handleSendOtp} className="space-y-3.5" autoComplete="off">
                        <Input
                            label="شماره موبایل (ایران)"
                            type="tel"
                            dir="ltr"
                            inputMode="tel"
                            maxLength={11}
                            placeholder="09123456789"
                            value={phoneNumber}
                            onChange={(e) => setPhoneNumber(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 11))}
                            disabled={isLoading}
                            className="h-11 text-sm text-center font-mono tracking-widest font-bold"
                        />

                        <div className="flex justify-end gap-2 pt-2 border-t border-zinc-800">
                            <Button type="button" variant="ghost" onClick={onClose} className="h-10 text-xs">
                                فعلاً نه
                            </Button>
                            <Button type="submit" variant="amber" isLoading={isLoading} className="h-10 text-xs font-bold">
                                <Smartphone className="w-4 h-4 ml-1.5" />
                                ارسال کد تایید
                            </Button>
                        </div>
                    </form>
                ) : (
                    <form onSubmit={handleVerifyOtp} className="space-y-3.5" autoComplete="off">
                        <div className="flex items-center justify-between text-xs bg-zinc-900/80 border border-zinc-800 rounded-xl px-3 py-2">
                            <span className="text-zinc-300">
                                ارسال به <strong dir="ltr" className="text-amber-400 font-mono">{maskedPhone}</strong>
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
                                تغییر شماره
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
                            value={code}
                            onChange={(e) => setCode(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 6))}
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
                                    ارسال مجدد کد
                                </button>
                            )}
                        </div>

                        <div className="flex justify-end gap-2 pt-2 border-t border-zinc-800">
                            <Button type="button" variant="ghost" onClick={onClose} className="h-10 text-xs">
                                انصراف
                            </Button>
                            <Button type="submit" variant="amber" isLoading={isLoading} className="h-10 text-xs font-bold">
                                <CheckCircle2 className="w-4 h-4 ml-1.5" />
                                تایید و ادامه
                            </Button>
                        </div>
                    </form>
                )}
            </div>
        </Modal>
    );
});

PhoneVerifyGateModal.displayName = "PhoneVerifyGateModal";
export default PhoneVerifyGateModal;