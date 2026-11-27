import api from "./axios";

export const authApi = {
  register: async (data) => {
    const res = await api.post("/auth/register", data);
    return res.data;
  },

  login: async (data) => {
    const res = await api.post("/auth/login", data);
    return res.data;
  },

  googleLogin: async (idToken) => {
    const res = await api.post("/auth/google", { idToken });
    return res.data;
  },

  sendPhoneOtp: async (phoneNumber) => {
    const res = await api.post("/auth/phone/send-otp", { phoneNumber });
    return res.data;
  },

  verifyPhoneOtp: async (phoneNumber, code) => {
    const res = await api.post("/auth/phone/verify-otp", { phoneNumber, code });
    return res.data;
  },

  completePhoneRegister: async (registrationTicket, username) => {
    const res = await api.post("/auth/phone/complete-register", { registrationTicket, username });
    return res.data;
  },

  forgotPassword: async (identifier) => {
    const res = await api.post("/auth/password/forgot", { identifier });
    return res.data;
  },

  validateResetToken: async (token) => {
    const res = await api.get("/auth/password/validate-token", { params: { token } });
    return res.data;
  },

  resetPassword: async (token, newPassword) => {
    const res = await api.post("/auth/password/reset", { token, newPassword });
    return res.data;
  },

  refreshToken: async () => {
    const res = await api.post("/auth/refresh");
    return res.data;
  },

  logout: async () => {
    const res = await api.post("/auth/logout");
    return res.data;
  },
};