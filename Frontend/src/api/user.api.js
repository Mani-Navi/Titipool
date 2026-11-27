import api from "./axios";

export const userApi = {
    getProfile: async () => {
        const res = await api.get("/user/profile");
        return res.data;
    },

    updateProfile: async (data) => {
        const res = await api.put("/user/profile", data);
        return res.data;
    },

    changePassword: async (data) => {
        const res = await api.post("/user/change-password", data);
        return res.data;
    },

    changeEmail: async (data) => {
        const res = await api.post("/user/change-email", data);
        return res.data;
    },

    // تایید اولیه شماره موبایل
    sendInitialPhoneOtp: async (phoneNumber) => {
        const res = await api.post("/user/phone/send-otp", { phoneNumber });
        return res.data;
    },

    verifyInitialPhoneOtp: async (phoneNumber, code) => {
        const res = await api.post("/user/phone/verify-otp", { phoneNumber, code });
        return res.data;
    },

    // تغییر ۲ مرحله‌ای شماره موبایل
    sendOldPhoneChangeOtp: async () => {
        const res = await api.post("/user/phone/change/send-old-otp");
        return res.data;
    },

    verifyOldPhoneChangeOtp: async (code) => {
        const res = await api.post("/user/phone/change/verify-old-otp", { code });
        return res.data;
    },

    sendNewPhoneChangeOtp: async (phoneChangeTicket, newPhoneNumber) => {
        const res = await api.post("/user/phone/change/send-new-otp", {
            phoneChangeTicket,
            newPhoneNumber,
        });
        return res.data;
    },

    verifyNewPhoneChangeOtp: async (phoneChangeTicket, newPhoneNumber, code) => {
        const res = await api.post("/user/phone/change/verify-new-otp", {
            phoneChangeTicket,
            newPhoneNumber,
            code,
        });
        return res.data;
    },

    sendVerificationCode: async () => {
        const res = await api.post("/user/send-verification-code");
        return res.data;
    },

    verifyCode: async (code) => {
        const res = await api.post("/user/verify-code", { code });
        return res.data;
    },
};