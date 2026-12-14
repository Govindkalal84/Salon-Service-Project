import { useState, type FC } from 'react';
import { useAuth } from '../context/AuthContext';
import type { OAuthProvider } from '../services/oauth';
import { Info } from 'lucide-react';

interface AuthProps {
  onNavigate: (page: string) => void;
}

const GoogleIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
    <path fill="#4285F4" d="M23.745 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-8.97z" />
    <path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.11-6.72-4.96H1.29v3.14C3.26 21.3 7.31 24 12 24z" />
    <path fill="#FBBC05" d="M5.28 14.24c-.24-.72-.38-1.49-.38-2.24s.14-1.52.38-2.24V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.99-3.14z" />
    <path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.99 3.14c.95-2.85 3.6-4.91 6.72-4.91z" />
  </svg>
);

const LinkedInIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M20.447 20.452h-3.554v-5.569c0-1.328-.027-3.037-1.852-3.037-1.853 0-2.136 1.445-2.136 2.939v5.667H9.351V9h3.414v1.561h.046c.477-.9 1.637-1.85 3.37-1.85 3.601 0 4.267 2.37 4.267 5.455v6.286zM5.337 7.433a2.062 2.062 0 01-2.063-2.065 2.064 2.064 0 112.063 2.065zm1.782 13.019H3.555V9h3.564v11.452zM22.225 0H1.771C.792 0 0 .774 0 1.729v20.542C0 23.227.792 24 1.771 24h20.451C23.2 24 24 23.227 24 22.271V1.729C24 .774 23.2 0 22.222 0h.003z" />
  </svg>
);

const GitHubIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M12 0C5.37 0 0 5.37 0 12c0 5.31 3.435 9.795 8.205 11.385.6.105.825-.255.825-.57 0-.285-.015-1.23-.015-2.235-3.015.555-3.795-.735-4.035-1.41-.135-.345-.72-1.41-1.23-1.695-.42-.225-1.02-.78-.015-.795.945-.015 1.62.87 1.845 1.23 1.08 1.815 2.805 1.305 3.495.99.105-.78.42-1.305.765-1.605-2.67-.3-5.46-1.335-5.46-5.925 0-1.305.465-2.385 1.23-3.225-.12-.3-.54-1.53.12-3.18 0 0 1.005-.315 3.3 1.23.96-.27 1.98-.405 3-.405s2.04.135 3 .405c2.295-1.56 3.3-1.23 3.3-1.23.66 1.65.24 2.88.12 3.18.765.84 1.23 1.905 1.23 3.225 0 4.605-2.805 5.625-5.475 5.925.435.375.81 1.095.81 2.22 0 1.605-.015 2.895-.015 3.3 0 .315.225.69.825.57A12.02 12.02 0 0024 12c0-6.63-5.37-12-12-12z" />
  </svg>
);

export const Auth: FC<AuthProps> = ({ onNavigate }) => {
  const { login, signup, startSocialLogin, demoMode, loading } = useAuth();
  const [activeTab, setActiveTab] = useState<'login' | 'signup'>('login');
  
  // Login State
  const [loginEmail, setLoginEmail] = useState('');
  const [loginPassword, setLoginPassword] = useState('');
  
  // Signup State
  const [signupName, setSignupName] = useState('');
  const [signupUsername, setSignupUsername] = useState('');
  const [signupEmail, setSignupEmail] = useState('');
  const [signupPassword, setSignupPassword] = useState('');
  const [signupRole, setSignupRole] = useState<'CUSTOMER' | 'SALON_OWNER'>('CUSTOMER');
  
  const [errorMsg, setErrorMsg] = useState('');
  const [oauthLoadingProvider, setOauthLoadingProvider] = useState<OAuthProvider | null>(null);

  const navigateByRole = (role?: string) => {
    if (role === 'SALON_OWNER') {
      onNavigate('owner-dashboard');
    } else if (role === 'ADMIN') {
      onNavigate('admin-dashboard');
    } else {
      onNavigate('home');
    }
  };

  const handleLoginSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg('');
    try {
      const data = await login(loginEmail, loginPassword);
      if (data) {
        navigateByRole(data.role);
      }
    } catch (e: any) {
      setErrorMsg(e.message || "Invalid credentials");
    }
  };

  const handleSignupSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg('');
    try {
      const data = await signup({
        fullName: signupName,
        username: signupUsername,
        email: signupEmail,
        password: signupPassword,
        role: signupRole
      });
      if (data) {
        navigateByRole(data.role);
      }
    } catch (e: any) {
      setErrorMsg(e.message || "Registration failed");
    }
  };

  const handleSocialAuth = async (provider: OAuthProvider) => {
    setErrorMsg('');
    setOauthLoadingProvider(provider);
    try {
      const data = await startSocialLogin(provider, signupRole);
      if (data) {
        navigateByRole(data.role);
      }
    } catch (e: any) {
      setErrorMsg(e.message || `Failed to start ${provider} sign-in`);
      setOauthLoadingProvider(null);
    }
  };

  const applyDemoPreset = (email: string) => {
    setLoginEmail(email);
    setLoginPassword('123');
  };

  const isBusy = loading || oauthLoadingProvider !== null;

  return (
    <div className="container" style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: 'calc(100vh - var(--header-height) - 100px)' }}>
      <div className="auth-wrapper" style={{ margin: '40px auto', width: '100%', maxWidth: '440px' }}>
        <div className="auth-tabs" style={{ display: 'flex', borderBottom: '1px solid var(--border-subtle)', marginBottom: '20px' }}>
          <button
            className={`auth-tab ${activeTab === 'login' ? 'active' : ''}`}
            onClick={() => { setActiveTab('login'); setErrorMsg(''); }}
            style={{ flex: 1, padding: '12px 0', border: 'none', background: 'none', cursor: 'pointer' }}
          >
            Login
          </button>
          <button
            className={`auth-tab ${activeTab === 'signup' ? 'active' : ''}`}
            onClick={() => { setActiveTab('signup'); setErrorMsg(''); }}
            style={{ flex: 1, padding: '12px 0', border: 'none', background: 'none', cursor: 'pointer' }}
          >
            Sign Up
          </button>
        </div>

        {demoMode && activeTab === 'login' && (
          <div style={{ background: 'rgba(212, 175, 55, 0.08)', border: '1px solid var(--border-glass)', borderRadius: 'var(--border-radius-md)', padding: '15px', marginBottom: '20px', fontSize: '13px' }}>
            <p className="gold-text" style={{ fontWeight: 700, marginBottom: '8px', display: 'flex', alignItems: 'center', gap: '6px' }}>
              <Info size={14} />
              <span>Demo Accounts (Click to auto-fill):</span>
            </p>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
              <button
                onClick={() => applyDemoPreset('customer@aura.com')}
                style={{ background: 'none', border: 'none', color: 'var(--text-primary)', textAlign: 'left', cursor: 'pointer', padding: '2px 0' }}
              >
                👤 <strong>Customer</strong>: customer@aura.com
              </button>
              <button
                onClick={() => applyDemoPreset('owner@aura.com')}
                style={{ background: 'none', border: 'none', color: 'var(--text-primary)', textAlign: 'left', cursor: 'pointer', padding: '2px 0' }}
              >
                💼 <strong>Owner</strong>: owner@aura.com
              </button>
              <button
                onClick={() => applyDemoPreset('admin@aura.com')}
                style={{ background: 'none', border: 'none', color: 'var(--text-primary)', textAlign: 'left', cursor: 'pointer', padding: '2px 0' }}
              >
                ⚙️ <strong>Admin</strong>: admin@aura.com
              </button>
            </div>
          </div>
        )}

        {errorMsg && (
          <div style={{ background: 'rgba(255, 69, 58, 0.1)', border: '1px solid var(--color-danger)', color: 'var(--color-danger)', padding: '10px 15px', borderRadius: 'var(--border-radius-md)', marginBottom: '20px', fontSize: '13px' }}>
            {errorMsg}
          </div>
        )}

        {activeTab === 'login' ? (
          <form onSubmit={handleLoginSubmit}>
            <div className="form-group">
              <label>Email Address</label>
              <div style={{ position: 'relative' }}>
                <input
                  type="email"
                  className="form-control"
                  required
                  placeholder="name@domain.com"
                  value={loginEmail}
                  onChange={(e) => setLoginEmail(e.target.value)}
                />
              </div>
            </div>
            <div className="form-group">
              <label>Password</label>
              <input
                type="password"
                className="form-control"
                required
                placeholder="••••••••"
                value={loginPassword}
                onChange={(e) => setLoginPassword(e.target.value)}
              />
            </div>
            <button type="submit" className="btn btn-gold w-full mt-4" disabled={isBusy}>
              {loading && !oauthLoadingProvider ? "Authenticating..." : "Access Account"}
            </button>
          </form>
        ) : (
          <form onSubmit={handleSignupSubmit}>
            <div className="form-group">
              <label>Full Name</label>
              <input
                type="text"
                className="form-control"
                required
                placeholder="Jane Doe"
                value={signupName}
                onChange={(e) => setSignupName(e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Username</label>
              <input
                type="text"
                className="form-control"
                required
                placeholder="janedoe"
                value={signupUsername}
                onChange={(e) => setSignupUsername(e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Email Address</label>
              <input
                type="email"
                className="form-control"
                required
                placeholder="name@domain.com"
                value={signupEmail}
                onChange={(e) => setSignupEmail(e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Password</label>
              <input
                type="password"
                className="form-control"
                required
                placeholder="Minimum 6 characters"
                value={signupPassword}
                onChange={(e) => setSignupPassword(e.target.value)}
              />
            </div>
            <div className="form-group">
              <label>Account Type</label>
              <select
                className="form-control"
                value={signupRole}
                onChange={(e) => setSignupRole(e.target.value as any)}
              >
                <option value="CUSTOMER">Customer (Book Treatments)</option>
                <option value="SALON_OWNER">Salon Owner (List & Manage)</option>
              </select>
            </div>
            <button type="submit" className="btn btn-gold w-full mt-4" disabled={isBusy}>
              {loading && !oauthLoadingProvider ? "Creating Profile..." : "Create Account"}
            </button>
          </form>
        )}

        <div className="social-divider">
          <span>Or continue with</span>
        </div>

        <div className="social-role-toggle" role="group" aria-label="Select account role for social login">
          <button
            type="button"
            className={`social-role-pill ${signupRole === 'CUSTOMER' ? 'active' : ''}`}
            onClick={() => setSignupRole('CUSTOMER')}
            disabled={isBusy}
          >
            Customer Account
          </button>
          <button
            type="button"
            className={`social-role-pill ${signupRole === 'SALON_OWNER' ? 'active' : ''}`}
            onClick={() => setSignupRole('SALON_OWNER')}
            disabled={isBusy}
          >
            Salon Owner Account
          </button>
        </div>

        <div className="social-login-list">
          <button
            type="button"
            className="social-btn google"
            onClick={() => handleSocialAuth('google')}
            disabled={isBusy}
          >
            <GoogleIcon />
            <span>{oauthLoadingProvider === 'google' ? 'Redirecting to Google...' : 'Continue with Google'}</span>
          </button>

          <button
            type="button"
            className="social-btn linkedin"
            onClick={() => handleSocialAuth('linkedin')}
            disabled={isBusy}
          >
            <LinkedInIcon />
            <span>{oauthLoadingProvider === 'linkedin' ? 'Redirecting to LinkedIn...' : 'Continue with LinkedIn'}</span>
          </button>

          <button
            type="button"
            className="social-btn github"
            onClick={() => handleSocialAuth('github')}
            disabled={isBusy}
          >
            <GitHubIcon />
            <span>{oauthLoadingProvider === 'github' ? 'Redirecting to GitHub...' : 'Continue with GitHub'}</span>
          </button>
        </div>

        <p style={{ fontSize: '11px', color: 'var(--text-muted)', textAlign: 'center', marginTop: '12px' }}>
          Customers and Salon Owners sign in with their own Google, LinkedIn, or GitHub account. Existing accounts keep their saved role.
        </p>
      </div>
    </div>
  );
};
