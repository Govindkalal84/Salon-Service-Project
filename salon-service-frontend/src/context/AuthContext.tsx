import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { apiRequest, getInitialAuthState, registerLogoutHandler } from '../services/api';
import { isDemoModeActive, setDemoModeActive, initDemoDatabase } from '../services/mockApi';
import {
  buildFrontendAuthorizationUrl,
  createOAuthState,
  getFrontendOAuthClientId,
  getOAuthRedirectUri,
  type OAuthProvider
} from '../services/oauth';

export interface UserProfile {
  id: number;
  fullName: string;
  username: string;
  email: string;
  role: 'CUSTOMER' | 'SALON_OWNER' | 'ADMIN';
  avatarUrl?: string;
  authProvider?: string;
}

export interface AppNotification {
  id: number;
  type: string;
  description: string;
  isRead: boolean;
  userId: number;
  bookingId: number | null;
  salonId: number | null;
  createdAt: string;
}

interface AuthContextType {
  user: UserProfile | null;
  jwt: string | null;
  role: 'CUSTOMER' | 'SALON_OWNER' | 'ADMIN' | null;
  demoMode: boolean;
  notifications: AppNotification[];
  unreadCount: number;
  loading: boolean;
  login: (email: string, password: string) => Promise<any>;
  signup: (formData: any) => Promise<any>;
  startSocialLogin: (provider: OAuthProvider, role?: 'CUSTOMER' | 'SALON_OWNER') => Promise<any>;
  completeOAuthCallback: (provider: OAuthProvider, code: string, redirectUri: string, role?: 'CUSTOMER' | 'SALON_OWNER') => Promise<any>;
  logout: () => void;
  toggleDemoMode: (val?: boolean) => void;
  fetchNotifications: () => Promise<void>;
  markNotificationRead: (id: number) => Promise<void>;
  refreshProfile: () => Promise<void>;
  showToast: (message: string, type: 'success' | 'warning' | 'danger' | 'info') => void;
  toast: { message: string; type: 'success' | 'warning' | 'danger' | 'info' } | null;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [auth, setAuth] = useState(getInitialAuthState());
  const [userProfile, setUserProfile] = useState<UserProfile | null>(null);
  const [demoMode, setDemoMode] = useState<boolean>(false);
  const [notifications, setNotifications] = useState<AppNotification[]>([]);
  const [loading, setLoading] = useState(false);
  const [toast, setToast] = useState<{ message: string; type: 'success' | 'warning' | 'danger' | 'info' } | null>(null);

  // Helper to show custom micro-animated toast
  const showToast = useCallback((message: string, type: 'success' | 'warning' | 'danger' | 'info') => {
    setToast({ message, type });
    setTimeout(() => {
      setToast(prev => prev?.message === message ? null : prev);
    }, 4000);
  }, []);

  // Ensure Demo Mode is explicitly OFF by default
  useEffect(() => {
    localStorage.setItem("demo_mode", "false");
    setDemoMode(false);
  }, []);

  const logout = useCallback(() => {
    localStorage.removeItem("jwt");
    localStorage.removeItem("refresh_token");
    localStorage.removeItem("user_role");
    localStorage.removeItem("demo_current_user_id");
    
    setAuth({
      user: null,
      jwt: null,
      refreshToken: null,
      role: null
    });
    setUserProfile(null);
    setNotifications([]);
    showToast("Logged out successfully", "info");
  }, [showToast]);

  const toggleDemoMode = useCallback((val?: boolean) => {
    const nextVal = val !== undefined ? val : !demoMode;
    setDemoModeActive(nextVal);
    setDemoMode(nextVal);
    
    if (nextVal) {
      initDemoDatabase();
    }
    
    // Clear tokens/user profile on toggle to avoid cross-mode leaks
    localStorage.removeItem("jwt");
    localStorage.removeItem("refresh_token");
    localStorage.removeItem("user_role");
    localStorage.removeItem("demo_current_user_id");
    setAuth({ user: null, jwt: null, refreshToken: null, role: null });
    setUserProfile(null);
    setNotifications([]);
    
    showToast(`Switched to ${nextVal ? 'Local Demo' : 'Live Gateway'} Mode`, "success");
  }, [demoMode, showToast]);

  // Hook into api.ts logout handler
  useEffect(() => {
    registerLogoutHandler(logout);
  }, [logout]);

  const fetchUserProfile = useCallback(async () => {
    if (!auth.jwt && !isDemoModeActive()) return;
    try {
      const profile = await apiRequest("/api/users/profile");
      setUserProfile(profile);
      if (auth.role !== profile.role) {
        localStorage.setItem("user_role", profile.role);
        setAuth(prev => ({ ...prev, role: profile.role }));
      }
    } catch (e: any) {
      console.error("Failed to load user profile", e);
    }
  }, [auth.jwt, auth.role]);

  const fetchNotifications = useCallback(async () => {
    if (!userProfile) return;
    try {
      let endpoint = `/api/notifications/user/${userProfile.id}`;
      if (userProfile.role === 'SALON_OWNER') {
        const salon = await apiRequest("/api/salons/owner", { noFailover: true });
        if (salon) {
          endpoint = `/api/notifications/salon-owner/salon/${salon.id}`;
        }
      }
      const data = await apiRequest(endpoint, { noFailover: true });
      setNotifications(Array.isArray(data) ? data : []);
    } catch (e: any) {
      console.error("Notifications fetch failed", e);
    }
  }, [userProfile]);

  const markNotificationRead = async (id: number) => {
    try {
      await apiRequest(`/api/notifications/${id}/read`, { method: "PUT", noFailover: true });
      setNotifications(prev => 
        prev.map(n => n.id === id ? { ...n, isRead: true } : n)
      );
    } catch (e: any) {
      console.error("Mark notification read failed", e);
    }
  };

  const login = async (email: string, password: string) => {
    setLoading(true);
    try {
      const data = await apiRequest("/auth/login", {
        method: "POST",
        body: { email, password }
      });
      
      localStorage.setItem("jwt", data.jwt);
      localStorage.setItem("refresh_token", data.refresh_token);
      localStorage.setItem("user_role", data.role || "CUSTOMER");
      
      setAuth({
        user: null,
        jwt: data.jwt,
        refreshToken: data.refresh_token,
        role: data.role || "CUSTOMER"
      });
      
      showToast("Access Granted. Welcome to BBeauty!", "success");
      setLoading(false);
      return data;
    } catch (e: any) {
      setLoading(false);
      throw e;
    }
  };

  const signup = async (formData: any) => {
    setLoading(true);
    try {
      const data = await apiRequest("/auth/signup", {
        method: "POST",
        body: formData
      });
      
      localStorage.setItem("jwt", data.jwt);
      localStorage.setItem("refresh_token", data.refresh_token);
      localStorage.setItem("user_role", data.role || formData.role);
      
      setAuth({
        user: null,
        jwt: data.jwt,
        refreshToken: data.refresh_token,
        role: data.role || formData.role
      });
      
      showToast("Profile created successfully!", "success");
      setLoading(false);
      return data;
    } catch (e: any) {
      setLoading(false);
      throw e;
    }
  };

  const applyAuthSession = useCallback((data: any, fallbackRole: 'CUSTOMER' | 'SALON_OWNER' | 'ADMIN' = 'CUSTOMER') => {
    const resolvedRole = data.role || fallbackRole;
    localStorage.setItem("jwt", data.jwt);
    if (data.refresh_token) {
      localStorage.setItem("refresh_token", data.refresh_token);
    }
    localStorage.setItem("user_role", resolvedRole);

    setAuth({
      user: null,
      jwt: data.jwt,
      refreshToken: data.refresh_token || null,
      role: resolvedRole
    });
  }, []);

  const completeOAuthCallback = useCallback(async (
    provider: OAuthProvider,
    code: string,
    redirectUri: string,
    role: 'CUSTOMER' | 'SALON_OWNER' = 'CUSTOMER'
  ) => {
    setLoading(true);
    try {
      const data = await apiRequest("/auth/oauth/callback", {
        method: "POST",
        timeout: 45000,
        body: {
          provider,
          code,
          redirectUri,
          role
        }
      });

      if (!data || !data.jwt) {
        throw new Error(data?.message || `Failed to complete ${provider} sign-in`);
      }

      applyAuthSession(data, role);
      const label = provider.charAt(0).toUpperCase() + provider.slice(1);
      showToast(`Signed in with ${label}. Welcome to BBeauty!`, "success");
      setLoading(false);
      return data;
    } catch (e: any) {
      setLoading(false);
      const rawMsg = e?.message || '';
      if (rawMsg.includes('No static resource')) {
        const upper = provider.toUpperCase();
        throw new Error(
          `Backend user-service on Render is still running an older build (OAuth endpoint not live yet). Redeploy user-service from latest main and set ${upper}_CLIENT_ID & ${upper}_CLIENT_SECRET in Render Environment Variables.`
        );
      }
      throw e;
    }
  }, [applyAuthSession, showToast]);

  const startSocialLogin = useCallback(async (
    provider: OAuthProvider,
    role: 'CUSTOMER' | 'SALON_OWNER' = 'CUSTOMER'
  ) => {
    if (isDemoModeActive()) {
      const data = await apiRequest("/auth/oauth/callback", {
        method: "POST",
        body: { provider, code: "demo_code", redirectUri: getOAuthRedirectUri(), role }
      });
      applyAuthSession(data, role);
      const label = provider.charAt(0).toUpperCase() + provider.slice(1);
      showToast(`Demo sign-in with ${label} successful!`, "success");
      return data;
    }

    setLoading(true);
    try {
      const redirectUri = getOAuthRedirectUri();
      const state = createOAuthState(provider, role);

      const frontendClientId = getFrontendOAuthClientId(provider);
      let authUrl = '';

      if (frontendClientId) {
        authUrl = buildFrontendAuthorizationUrl(provider, frontendClientId, redirectUri, state);
      } else {
        const res = await apiRequest(
          `/auth/oauth/${provider}/url?redirectUri=${encodeURIComponent(redirectUri)}&state=${encodeURIComponent(state)}`,
          { timeout: 30000 }
        );
        if (!res || !res.url) {
          throw new Error(res?.message || `${provider} login is not configured yet.`);
        }
        authUrl = res.url;
      }

      window.location.assign(authUrl);
      return null;
    } catch (e: any) {
      setLoading(false);
      const rawMsg = e?.message || '';
      if (rawMsg.includes('No static resource')) {
        const upper = provider.toUpperCase();
        throw new Error(
          `Backend user-service on Render is still running an older build (OAuth endpoint not live yet). Redeploy user-service from latest main and set ${upper}_CLIENT_ID & ${upper}_CLIENT_SECRET in Render Environment Variables.`
        );
      }
      throw e;
    }
  }, [applyAuthSession, showToast]);

  // Sync profile details when auth changes
  useEffect(() => {
    if (auth.jwt || (demoMode && localStorage.getItem("demo_current_user_id"))) {
      fetchUserProfile();
    }
  }, [auth.jwt, demoMode, fetchUserProfile]);

  // Notifications poll timer
  useEffect(() => {
    if (userProfile) {
      fetchNotifications();
      const interval = setInterval(() => {
        fetchNotifications();
      }, 15000);
      return () => clearInterval(interval);
    }
  }, [userProfile, fetchNotifications]);

  const unreadCount = notifications.filter(n => !n.isRead).length;

  return (
    <AuthContext.Provider
      value={{
        user: userProfile,
        jwt: auth.jwt,
        role: auth.role,
        demoMode,
        notifications,
        unreadCount,
        loading,
        login,
        signup,
        startSocialLogin,
        completeOAuthCallback,
        logout,
        toggleDemoMode,
        fetchNotifications,
        markNotificationRead,
        refreshProfile: fetchUserProfile,
        showToast,
        toast
      }}
    >
      {children}
      
      {/* Dynamic Toast Renderer */}
      {toast && (
        <div id="toast-container">
          <div className={`toast ${toast.type}`}>
            <span className="toast-message">{toast.message}</span>
          </div>
        </div>
      )}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
