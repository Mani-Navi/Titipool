import React, { useState, useEffect, useMemo } from "react";
import { Link, useSearchParams, useNavigate } from "react-router-dom";
import { ShieldCheck, AlertCircle, CheckCircle2, Eye, EyeOff, Check, X } from "lucide-react";
import { authApi } from "../../api/auth.api.js";
import { usePageTitle } from "../../hooks/usePageTitle.js";
import { Button } from "../../components/ui/Button.jsx";
import { Input } from "../../components/ui/Input.jsx";
import { Footer } from "../../components/layout/Footer.jsx";

const checkCriteria = (pass = "") => [
    { label: "حداقل ۸ کاراکتر", valid: pass.length >= 8 },
    { label: "حروف کوچک و بزرگ", valid: /[a-z]/.test(pass) && /[A-Z]/.test(pass) },
    { label: "حداقل یک عدد", valid: /\d/.test(pass) },
    { label: "نماد خاص (!@#$)", valid: /[^A-Za-z0-9]/.test(pass) },
];

export const ResetPasswordPage = () => {
    usePageTitle("تعیین رمز عبور جدید");
    const [searchParams] = useSearchParams();
    const navigate = useNavigate();

    const token = searchParams.get("t") || searchParams.get("token") || "";

    const [status, setStatus] = useState("checking"); // "checking" | "valid" | "invalid" | "done"
    const [targetUsername, setTargetUsername] = useState("");
    const [newPassword, setNewPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");
    const [showPass, setShowPass] = useState(false);
    const [isSubmitting, setIsSubmitting] = useState(false);
    const [error, setError] = useState("");

    const criteria = useMemo(() => checkCriteria(newPassword), [newPassword]);

    useEffect(() => {
        if (!token) {
            setStatus("invalid");
            setError("لینک بازنشانی ناقص یا نامعتبر است.");
            return;
        }

        authApi
            .validateResetToken(token)
            .then((res) => {
                setTargetUsername(res?.username || "");
                setStatus("valid");
            })
            .catch((err) => {
                setStatus("invalid");
                setError(err?.response?.data?.error || "لینک بازنشانی منقضی یا قبلاً استفاده شده است.");
            });
    }, [token]);

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError("");

        if (newPassword.length < 8) {
            setError("رمز عبور جدید باید حداقل ۸ کاراکتر باشد.");
            return;
        }
        if (newPassword !== confirmPassword) {
            setError("رمز عبور جدید و تکرار آن یکسان نیستند.");
            return;
        }

        try {
            setIsSubmitting(true);
            await authApi.resetPassword(token, newPassword);
            setStatus("done");
        } catch (err) {
            setError(err?.response?.data?.error || "خطا در تغییر رمز عبور.");
        } finally {
            setIsSubmitting(false);
        }
    };

    return (
        <div className="min-h-screen w-full bg-[#090a0f] text-zinc-100 flex flex-col font-fa select-none" dir="rtl">
            <main className="flex-1 flex items-center justify-center p-4">
                <div className="w-full max-w-md glass-card border border-zinc-800/80 rounded-3xl p-6 sm:p-8 shadow-2xl space-y-5 animate-fade-in-up">
                    <div className="text-center space-y-2">
                        <div className="w-12 h-12 mx-auto rounded-2xl bg-amber-500/10 border border-amber-500/30 text-amber-400 flex items-center justify-center">
                            <ShieldCheck className="w-6 h-6" />
                        </div>
                        <h1 className="text-xl font-black text-zinc-100">ساخت رمز عبور جدید</h1>
                        {targetUsername && status === "valid" && (
                            <p className="text-xs text-zinc-400">
                                حساب کاربری: <strong className="text-amber-400 font-mono">{targetUsername}</strong>
                            </p>
                        )}
                    </div>

                    {status === "checking" && (
                        <div className="py-8 text-center text-xs text-zinc-400 animate-pulse">
                            در حال بررسی اعتبار لینک یک‌بارمصرف...
                        </div>
                    )}

                    {status === "invalid" && (
                        <div className="p-4 rounded-2xl bg-rose-500/10 border border-rose-500/30 text-rose-300 text-xs text-center space-y-3">
                            <AlertCircle className="w-8 h-8 text-rose-400 mx-auto" />
                            <p className="font-bold">{error}</p>
                            <Link
                                to="/forgot-password"
                                className="inline-block px-5 py-2 rounded-xl bg-amber-500 text-zinc-950 font-bold text-xs"
                            >
                                درخواست لینک جدید
                            </Link>
                        </div>
                    )}

                    {status === "done" && (
                        <div className="p-4 rounded-2xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-300 text-xs text-center space-y-3">
                            <CheckCircle2 className="w-8 h-8 text-emerald-400 mx-auto" />
                            <p className="font-bold">رمز عبور شما با موفقیت تغییر یافت و نشست‌های قبلی باطل شدند.</p>
                            <Button
                                variant="amber"
                                size="sm"
                                onClick={() => navigate("/login", { replace: true })}
                                className="w-full h-10 font-bold text-xs"
                            >
                                ورود با رمز عبور جدید
                            </Button>
                        </div>
                    )}

                    {status === "valid" && (
                        <form onSubmit={handleSubmit} className="space-y-3.5" autoComplete="off">
                            {error && (
                                <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-400 text-xs font-semibold flex items-center gap-2">
                                    <AlertCircle className="w-4 h-4 shrink-0" />
                                    <span>{error}</span>
                                </div>
                            )}

                            <div className="relative">
                                <Input
                                    label="رمز عبور جدید"
                                    type={showPass ? "text" : "password"}
                                    dir="ltr"
                                    autoComplete="new-password"
                                    placeholder="••••••••"
                                    value={newPassword}
                                    onChange={(e) => setNewPassword(e.target.value)}
                                    disabled={isSubmitting}
                                    className="h-10 text-sm pl-11 text-left font-mono"
                                />
                                <button
                                    type="button"
                                    onClick={() => setShowPass(!showPass)}
                                    className="absolute left-2.5 top-[38px] -translate-y-1/2 text-zinc-400 hover:text-zinc-200 p-1.5 cursor-pointer"
                                    tabIndex={-1}
                                >
                                    {showPass ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                                </button>
                            </div>

                            {newPassword.length > 0 && (
                                <div className="grid grid-cols-2 gap-1.5 p-2.5 rounded-xl bg-zinc-900/90 border border-zinc-800 text-[10px]">
                                    {criteria.map((c, idx) => (
                                        <div key={idx} className={`flex items-center gap-1 ${c.valid ? "text-emerald-400" : "text-zinc-500"}`}>
                                            {c.valid ? <Check className="w-3 h-3" /> : <X className="w-3 h-3" />}
                                            <span>{c.label}</span>
                                        </div>
                                    ))}
                                </div>
                            )}

                            <Input
                                label="تکرار رمز عبور جدید"
                                type={showPass ? "text" : "password"}
                                dir="ltr"
                                autoComplete="new-password"
                                placeholder="••••••••"
                                value={confirmPassword}
                                onChange={(e) => setConfirmPassword(e.target.value)}
                                disabled={isSubmitting}
                                className="h-10 text-sm text-left font-mono"
                            />

                            <Button
                                type="submit"
                                variant="amber"
                                isLoading={isSubmitting}
                                className="w-full h-11 font-bold text-xs sm:text-sm"
                            >
                                ثبت رمز عبور جدید
                            </Button>
                        </form>
                    )}
                </div>
            </main>
            <Footer />
        </div>
    );
};

export default ResetPasswordPage;