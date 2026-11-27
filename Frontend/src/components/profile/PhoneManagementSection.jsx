import React, { useState, useEffect, memo } from "react";
import { Smartphone, CheckCircle2, ShieldCheck, Timer, Send, RefreshCw, AlertCircle } from "lucide-react";
import { userApi } from "../../api/user.api.js";
import { useAuthStore } from "../../stores/auth.store.js";
import { Button } from "../ui/Button.jsx";
import { Input } from "../ui/Input.jsx";

const toEnglishDigits = (str = "") =>
    String(str)
        .replace(/[۰-۹]/g, (d) => String("۰۱۲۳۴۵۶۷۸۹".indexOf(d)))
        .replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d)));

const formatDisplayPhone = (e164) => {
    if (!e164) return "";
    return e164.startsWith("+98") ? "0" + e164.substring(3) : e164;
};

export const PhoneManagementSection = memo(({ onFeedback }) => {
    const user = useAuthStore((state) => state.user);
    const updateUser = useAuthStore((state) => state.updateUser);

    const isPhoneVerified = Boolean(user?.isPhoneVerified && user?.phoneNumber);

    // حالت تایید اولیه (وقتی شماره ندارد): "idle" | "otp_sent"
    const [initStep, setInitStep] = useState("idle");
    const [initPhone, setInitPhone] = useState("");
    const [initCode, setInitCode] = useState("");

    // حالت تغییر ۲ مرحله‌ای (وقتی شماره دارد): "idle" | "old_otp" | "new_phone" | "new_otp"
    const [changeStep, setChangeStep] = useState("idle");
    const [oldCode, setOldCode] = useState("");
    const [phoneChangeTicket, setPhoneChangeTicket] = useState("");
    const [newPhone, setNewPhone] = useState("");
    const [newCode, setNewCode] = useState("");

    const [timer, setTimer] = useState(0);
    const [isLoading, setIsLoading] = useState(false);

    useEffect(() => {
        if (timer <= 0) return;
        const interval = setInterval(() => setTimer((t) => Math.max(0, t - 1)), 1000);
        return () => clearInterval(interval);
    }, [timer]);

    const getErr = (err, fallback) =>
        err?.response?.data?.error || err?.response?.data?.message || fallback;

    // --- تایید اولیه شماره موبایل ---
    const handleSendInitialOtp = async (e) => {
        e?.preventDefault?.();
        const clean = toEnglishDigits(initPhone).replace(/\D/g, "");
        if (!/^09\d{9}$/.test(clean)) {
            onFeedback?.("error", "لطفاً شماره موبایل معتبر ۱۱ رقمی وارد کنید (مثلاً 09123456789)");
            return;
        }
        try {
            setIsLoading(true);
            const res = await userApi.sendInitialPhoneOtp(clean);
            setTimer(res.cooldownSeconds || 120);
            setInitStep("otp_sent");
            onFeedback?.("success", "کد تایید ۶ رقمی به موبایل شما پیامک شد.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "خطا در ارسال کد تایید."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleVerifyInitialOtp = async (e) => {
        e.preventDefault();
        const cleanCode = toEnglishDigits(initCode).replace(/\D/g, "");
        if (cleanCode.length !== 6) {
            onFeedback?.("error", "کد تایید باید ۶ رقم باشد.");
            return;
        }
        try {
            setIsLoading(true);
            const updated = await userApi.verifyInitialPhoneOtp(initPhone, cleanCode);
            updateUser(updated);
            setInitStep("idle");
            setInitPhone("");
            setInitCode("");
            setTimer(0);
            onFeedback?.("success", "شماره موبایل شما با موفقیت ثبت و تایید شد.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "کد وارد شده اشتباه یا منقضی است."));
        } finally {
            setIsLoading(false);
        }
    };

    // --- تغییر ۲ مرحله‌ای شماره موبایل ---
    const handleStartChangeSendOldOtp = async () => {
        try {
            setIsLoading(true);
            const res = await userApi.sendOldPhoneChangeOtp();
            setTimer(res.cooldownSeconds || 120);
            setOldCode("");
            setChangeStep("old_otp");
            onFeedback?.("success", "مرحله ۱: کد تایید به شماره موبایل فعلی شما ارسال شد.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "خطا در ارسال کد به شماره فعلی."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleVerifyOldOtp = async (e) => {
        e.preventDefault();
        const cleanCode = toEnglishDigits(oldCode).replace(/\D/g, "");
        if (cleanCode.length !== 6) {
            onFeedback?.("error", "کد ۶ رقمی شماره فعلی را وارد کنید.");
            return;
        }
        try {
            setIsLoading(true);
            const res = await userApi.verifyOldPhoneChangeOtp(cleanCode);
            setPhoneChangeTicket(res.phoneChangeTicket);
            setTimer(0);
            setNewPhone("");
            setChangeStep("new_phone");
            onFeedback?.("success", "شماره فعلی تایید شد! اکنون شماره موبایل جدید را وارد کنید.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "کد شماره فعلی اشتباه است."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleSendNewPhoneOtp = async (e) => {
        e.preventDefault();
        const clean = toEnglishDigits(newPhone).replace(/\D/g, "");
        if (!/^09\d{9}$/.test(clean)) {
            onFeedback?.("error", "لطفاً شماره موبایل جدید ۱۱ رقمی معتبر وارد کنید.");
            return;
        }
        try {
            setIsLoading(true);
            const res = await userApi.sendNewPhoneChangeOtp(phoneChangeTicket, clean);
            setTimer(res.cooldownSeconds || 120);
            setNewCode("");
            setChangeStep("new_otp");
            onFeedback?.("success", "مرحله ۲: کد تایید به شماره موبایل جدید ارسال شد.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "خطا در ارسال کد به شماره جدید."));
        } finally {
            setIsLoading(false);
        }
    };

    const handleVerifyNewPhoneOtp = async (e) => {
        e.preventDefault();
        const cleanCode = toEnglishDigits(newCode).replace(/\D/g, "");
        if (cleanCode.length !== 6) {
            onFeedback?.("error", "کد ۶ رقمی شماره جدید را وارد کنید.");
            return;
        }
        try {
            setIsLoading(true);
            const updated = await userApi.verifyNewPhoneChangeOtp(phoneChangeTicket, newPhone, cleanCode);
            updateUser(updated);
            setChangeStep("idle");
            setPhoneChangeTicket("");
            setOldCode("");
            setNewPhone("");
            setNewCode("");
            setTimer(0);
            onFeedback?.("success", "شماره موبایل شما با موفقیت به شماره جدید تغییر یافت.");
        } catch (err) {
            onFeedback?.("error", getErr(err, "کد شماره جدید اشتباه یا منقضی است."));
        } finally {
            setIsLoading(false);
        }
    };

    return (
        <div className="p-4 sm:p-5 rounded-2xl bg-zinc-900/80 border border-zinc-800 space-y-4">
            <div className="flex items-center justify-between">
                <div className="flex items-center gap-2.5">
                    <div className="w-9 h-9 rounded-xl bg-amber-500/10 border border-amber-500/30 text-amber-400 flex items-center justify-center">
                        <Smartphone className="w-4 h-4" />
                    </div>
                    <div>
                        <span className="text-[11px] text-zinc-400 block">شماره موبایل حساب کاربری:</span>
                        <div dir="ltr" className="text-xs sm:text-sm font-bold text-zinc-100 font-mono text-left">
                            {isPhoneVerified ? formatDisplayPhone(user.phoneNumber) : "ثبت نشده"}
                        </div>
                    </div>
                </div>

                {isPhoneVerified ? (
                    <span className="flex items-center gap-1 text-[11px] font-bold text-emerald-400 bg-emerald-500/10 border border-emerald-500/30 px-3 py-1 rounded-full">
                        <CheckCircle2 className="w-3.5 h-3.5" />
                        تایید شده
                    </span>
                ) : (
                    <span className="flex items-center gap-1 text-[11px] font-bold text-amber-400 bg-amber-500/10 border border-amber-500/30 px-3 py-1 rounded-full">
                        <AlertCircle className="w-3.5 h-3.5" />
                        تایید نشده
                    </span>
                )}
            </div>

            {!isPhoneVerified ? (
                <div className="pt-3 border-t border-zinc-800 space-y-3">
                    {initStep === "idle" ? (
                        <form onSubmit={handleSendInitialOtp} className="space-y-3" autoComplete="off">
                            <Input
                                label="ثبت و تایید شماره موبایل"
                                type="tel"
                                dir="ltr"
                                inputMode="tel"
                                maxLength={11}
                                placeholder="09123456789"
                                value={initPhone}
                                onChange={(e) => setInitPhone(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 11))}
                                disabled={isLoading}
                                className="h-10 text-sm text-center font-mono tracking-widest"
                            />
                            <Button type="submit" variant="amber" size="sm" isLoading={isLoading} className="w-full h-10 text-xs font-bold">
                                <Send className="w-3.5 h-3.5 ml-1.5" />
                                ارسال کد تایید پیامکی
                            </Button>
                        </form>
                    ) : (
                        <form onSubmit={handleVerifyInitialOtp} className="space-y-3" autoComplete="off">
                            <div className="flex items-center gap-2">
                                <input
                                    type="text"
                                    dir="ltr"
                                    inputMode="numeric"
                                    maxLength={6}
                                    value={initCode}
                                    onChange={(e) => setInitCode(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 6))}
                                    placeholder="کد ۶ رقمی"
                                    className="flex-1 bg-zinc-950 border border-zinc-700 rounded-xl px-3 py-2 text-center text-sm font-mono tracking-widest text-zinc-100 focus:border-amber-400 focus:outline-none"
                                />
                                <Button type="submit" variant="amber" size="sm" isLoading={isLoading} className="h-10 px-4 text-xs font-bold">
                                    تایید
                                </Button>
                            </div>
                            <div className="flex items-center justify-between text-[11px] text-zinc-400">
                                {timer > 0 ? (
                                    <span className="flex items-center gap-1 text-amber-400 font-mono">
                                        <Timer className="w-3.5 h-3.5" /> {timer} ثانیه
                                    </span>
                                ) : (
                                    <button type="button" onClick={handleSendInitialOtp} className="text-amber-400 hover:underline font-bold cursor-pointer">
                                        ارسال مجدد کد
                                    </button>
                                )}
                                <button type="button" onClick={() => setInitStep("idle")} className="text-zinc-400 hover:text-zinc-200 cursor-pointer">
                                    ویرایش شماره
                                </button>
                            </div>
                        </form>
                    )}
                </div>
            ) : (
                <div className="pt-3 border-t border-zinc-800 space-y-3">
                    {changeStep === "idle" && (
                        <div className="space-y-3">
                            <div className="p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs flex items-center gap-2">
                                <ShieldCheck className="w-4 h-4 shrink-0" />
                                <span>شماره موبایل شما تایید شده و امکان ساخت و ورود به اتاق‌ها فعال است.</span>
                            </div>
                            <Button
                                type="button"
                                variant="secondary"
                                size="sm"
                                isLoading={isLoading}
                                onClick={handleStartChangeSendOldOtp}
                                className="w-full h-10 text-xs font-bold"
                            >
                                <RefreshCw className="w-3.5 h-3.5 ml-1.5" />
                                درخواست تغییر شماره موبایل (نیاز به تایید شماره فعلی)
                            </Button>
                        </div>
                    )}

                    {changeStep === "old_otp" && (
                        <form onSubmit={handleVerifyOldOtp} className="space-y-3" autoComplete="off">
                            <p className="text-xs text-amber-300 font-medium">
                                مرحله ۱ از ۲: کد ۶ رقمی ارسال‌شده به شماره فعلی (<span dir="ltr" className="font-mono">{formatDisplayPhone(user.phoneNumber)}</span>) را وارد کنید:
                            </p>
                            <div className="flex items-center gap-2">
                                <input
                                    type="text"
                                    dir="ltr"
                                    inputMode="numeric"
                                    maxLength={6}
                                    value={oldCode}
                                    onChange={(e) => setOldCode(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 6))}
                                    placeholder="کد شماره فعلی"
                                    className="flex-1 bg-zinc-950 border border-zinc-700 rounded-xl px-3 py-2 text-center text-sm font-mono tracking-widest text-zinc-100 focus:border-amber-400 focus:outline-none"
                                />
                                <Button type="submit" variant="amber" size="sm" isLoading={isLoading} className="h-10 px-4 text-xs font-bold">
                                    تایید مرحله ۱
                                </Button>
                            </div>
                            <div className="flex justify-between text-[11px] text-zinc-400">
                                {timer > 0 ? (
                                    <span className="text-amber-400 font-mono">{timer} ثانیه تا ارسال مجدد</span>
                                ) : (
                                    <button type="button" onClick={handleStartChangeSendOldOtp} className="text-amber-400 hover:underline font-bold cursor-pointer">
                                        ارسال مجدد
                                    </button>
                                )}
                                <button type="button" onClick={() => setChangeStep("idle")} className="text-zinc-400 hover:text-zinc-200 cursor-pointer">
                                    انصراف
                                </button>
                            </div>
                        </form>
                    )}

                    {changeStep === "new_phone" && (
                        <form onSubmit={handleSendNewPhoneOtp} className="space-y-3" autoComplete="off">
                            <p className="text-xs text-emerald-300 font-medium">
                                مرحله ۲ از ۲: شماره فعلی تایید شد! اکنون شماره موبایل جدید خود را وارد کنید:
                            </p>
                            <Input
                                label="شماره موبایل جدید"
                                type="tel"
                                dir="ltr"
                                inputMode="tel"
                                maxLength={11}
                                placeholder="09123456789"
                                value={newPhone}
                                onChange={(e) => setNewPhone(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 11))}
                                disabled={isLoading}
                                className="h-10 text-sm text-center font-mono tracking-widest"
                            />
                            <div className="flex gap-2">
                                <Button type="button" variant="ghost" size="sm" onClick={() => setChangeStep("idle")} className="h-10 text-xs">
                                    انصراف
                                </Button>
                                <Button type="submit" variant="amber" size="sm" isLoading={isLoading} className="flex-1 h-10 text-xs font-bold">
                                    ارسال کد به شماره جدید
                                </Button>
                            </div>
                        </form>
                    )}

                    {changeStep === "new_otp" && (
                        <form onSubmit={handleVerifyNewPhoneOtp} className="space-y-3" autoComplete="off">
                            <p className="text-xs text-amber-300 font-medium">
                                کد ۶ رقمی ارسال‌شده به شماره جدید (<span dir="ltr" className="font-mono">{newPhone}</span>) را وارد کنید:
                            </p>
                            <div className="flex items-center gap-2">
                                <input
                                    type="text"
                                    dir="ltr"
                                    inputMode="numeric"
                                    maxLength={6}
                                    value={newCode}
                                    onChange={(e) => setNewCode(toEnglishDigits(e.target.value).replace(/\D/g, "").slice(0, 6))}
                                    placeholder="کد شماره جدید"
                                    className="flex-1 bg-zinc-950 border border-zinc-700 rounded-xl px-3 py-2 text-center text-sm font-mono tracking-widest text-zinc-100 focus:border-amber-400 focus:outline-none"
                                />
                                <Button type="submit" variant="amber" size="sm" isLoading={isLoading} className="h-10 px-4 text-xs font-bold">
                                    ثبت نهایی شماره
                                </Button>
                            </div>
                            <button type="button" onClick={() => setChangeStep("new_phone")} className="text-[11px] text-zinc-400 hover:text-zinc-200 cursor-pointer">
                                ویرایش شماره جدید
                            </button>
                        </form>
                    )}
                </div>
            )}
        </div>
    );
});

PhoneManagementSection.displayName = "PhoneManagementSection";
export default PhoneManagementSection;