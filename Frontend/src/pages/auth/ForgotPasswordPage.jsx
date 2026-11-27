import React, { useState } from "react";
import { Link } from "react-router-dom";
import { ArrowRight, KeyRound, CheckCircle2, AlertCircle, Send } from "lucide-react";
import { authApi } from "../../api/auth.api.js";
import { usePageTitle } from "../../hooks/usePageTitle.js";
import { Button } from "../../components/ui/Button.jsx";
import { Input } from "../../components/ui/Input.jsx";
import { Footer } from "../../components/layout/Footer.jsx";

export const ForgotPasswordPage = () => {
    usePageTitle("بازیابی رمز عبور");
    const [identifier, setIdentifier] = useState("");
    const [isLoading, setIsLoading] = useState(false);
    const [sentMessage, setSentMessage] = useState("");
    const [error, setError] = useState("");

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError("");
        setSentMessage("");

        if (!identifier.trim()) {
            setError("لطفاً شماره موبایل یا ایمیل حساب خود را وارد کنید.");
            return;
        }

        try {
            setIsLoading(true);
            const res = await authApi.forgotPassword(identifier.trim());
            setSentMessage(
                res?.message ||
                "در صورت وجود حساب با شماره تاییدشده، لینک یک‌بارمصرف بازنشانی رمز عبور به موبایل شما پیامک شد."
            );
        } catch (err) {
            setError(err?.response?.data?.error || err?.response?.data?.message || "خطا در ارسال درخواست بازیابی رمز.");
        } finally {
            setIsLoading(false);
        }
    };

    return (
        <div className="min-h-screen w-full bg-[#090a0f] text-zinc-100 flex flex-col font-fa select-none" dir="rtl">
            <header className="w-full max-w-md mx-auto px-4 pt-6">
                <Link
                    to="/login"
                    className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-xl bg-zinc-900/80 hover:bg-zinc-800 border border-zinc-800 text-xs font-bold text-zinc-300 hover:text-white transition-all"
                >
                    <ArrowRight className="w-3.5 h-3.5 text-amber-400" />
                    <span>بازگشت به ورود</span>
                </Link>
            </header>

            <main className="flex-1 flex items-center justify-center p-4">
                <div className="w-full max-w-md glass-card border border-zinc-800/80 rounded-3xl p-6 sm:p-8 shadow-2xl space-y-5 animate-fade-in-up">
                    <div className="text-center space-y-2">
                        <div className="w-12 h-12 mx-auto rounded-2xl bg-amber-500/10 border border-amber-500/30 text-amber-400 flex items-center justify-center">
                            <KeyRound className="w-6 h-6" />
                        </div>
                        <h1 className="text-xl font-black text-zinc-100">فراموشی رمز عبور</h1>
                        <p className="text-xs text-zinc-400 leading-relaxed">
                            شماره موبایل (یا ایمیل) حساب خود را وارد کنید تا لینک یک‌بارمصرف ساخت رمز جدید به شماره موبایل تاییدشده شما پیامک شود.
                        </p>
                    </div>

                    {sentMessage ? (
                        <div className="p-4 rounded-2xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-300 text-xs leading-relaxed space-y-3 text-center">
                            <CheckCircle2 className="w-8 h-8 text-emerald-400 mx-auto" />
                            <p className="font-bold">{sentMessage}</p>
                            <p className="text-[11px] text-zinc-400">
                                این لینک فقط به مدت ۱۵ دقیقه و برای یک بار معتبر است.
                            </p>
                            <Link
                                to="/login"
                                className="inline-block mt-2 px-5 py-2 rounded-xl bg-zinc-900 hover:bg-zinc-800 border border-zinc-700 text-zinc-200 font-bold text-xs"
                            >
                                بازگشت به صفحه ورود
                            </Link>
                        </div>
                    ) : (
                        <form onSubmit={handleSubmit} className="space-y-4">
                            {error && (
                                <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-400 text-xs font-semibold flex items-center gap-2">
                                    <AlertCircle className="w-4 h-4 shrink-0" />
                                    <span>{error}</span>
                                </div>
                            )}

                            <Input
                                label="شماره موبایل یا ایمیل"
                                dir="ltr"
                                placeholder="09123456789 یا name@gmail.com"
                                value={identifier}
                                onChange={(e) => setIdentifier(e.target.value)}
                                disabled={isLoading}
                                className="h-11 text-sm text-center font-mono"
                            />

                            <Button
                                type="submit"
                                variant="amber"
                                isLoading={isLoading}
                                className="w-full h-11 font-bold text-xs sm:text-sm"
                            >
                                <Send className="w-4 h-4 ml-1.5" />
                                <span>ارسال لینک بازنشانی پیامکی</span>
                            </Button>
                        </form>
                    )}
                </div>
            </main>

            <Footer />
        </div>
    );
};

export default ForgotPasswordPage;