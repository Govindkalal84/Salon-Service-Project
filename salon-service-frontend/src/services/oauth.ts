export type OAuthProvider = 'google' | 'linkedin' | 'github';

export interface OAuthStatePayload {
  provider: OAuthProvider;
  role: 'CUSTOMER' | 'SALON_OWNER';
  nonce: string;
}

const OAUTH_PENDING_KEY = 'bbeauty_oauth_pending';

export function getOAuthRedirectUri(): string {
  // Always canonical root path with trailing slash for exact OAuth provider redirect_uri matching
  return `${window.location.origin}/`;
}

function toBase64Url(str: string): string {
  return btoa(str).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64Url(str: string): string {
  const padded = str.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((str.length + 3) % 4);
  return atob(padded);
}

export function createOAuthState(provider: OAuthProvider, role: 'CUSTOMER' | 'SALON_OWNER' = 'CUSTOMER'): string {
  const randomBytes = new Uint8Array(16);
  window.crypto.getRandomValues(randomBytes);
  const nonce = Array.from(randomBytes, b => b.toString(16).padStart(2, '0')).join('');

  const payload: OAuthStatePayload = { provider, role, nonce };
  sessionStorage.setItem(OAUTH_PENDING_KEY, JSON.stringify(payload));
  return toBase64Url(JSON.stringify(payload));
}

export function consumeOAuthState(stateParam: string | null): OAuthStatePayload | null {
  const savedRaw = sessionStorage.getItem(OAUTH_PENDING_KEY);
  sessionStorage.removeItem(OAUTH_PENDING_KEY);

  if (!stateParam) return null;
  try {
    const decoded = JSON.parse(fromBase64Url(stateParam)) as OAuthStatePayload;
    if (!decoded || !decoded.provider || !decoded.nonce) return null;

    if (savedRaw) {
      const saved = JSON.parse(savedRaw) as OAuthStatePayload;
      if (saved.nonce !== decoded.nonce) {
        return null;
      }
    }
    return decoded;
  } catch {
    return null;
  }
}

export function getFrontendOAuthClientId(provider: OAuthProvider): string {
  switch (provider) {
    case 'google':
      return (import.meta.env.VITE_GOOGLE_CLIENT_ID || '').trim();
    case 'github':
      return (import.meta.env.VITE_GITHUB_CLIENT_ID || '').trim();
    case 'linkedin':
      return (import.meta.env.VITE_LINKEDIN_CLIENT_ID || '').trim();
  }
}

export function buildFrontendAuthorizationUrl(
  provider: OAuthProvider,
  clientId: string,
  redirectUri: string,
  state: string
): string {
  const encRedirect = encodeURIComponent(redirectUri);
  const encState = encodeURIComponent(state);

  switch (provider) {
    case 'google':
      return `https://accounts.google.com/o/oauth2/v2/auth?client_id=${encodeURIComponent(clientId)}&redirect_uri=${encRedirect}&response_type=code&scope=${encodeURIComponent('openid email profile')}&access_type=offline&prompt=select_account&state=${encState}`;
    case 'github':
      return `https://github.com/login/oauth/authorize?client_id=${encodeURIComponent(clientId)}&redirect_uri=${encRedirect}&scope=${encodeURIComponent('read:user user:email')}&state=${encState}`;
    case 'linkedin':
      return `https://www.linkedin.com/oauth/v2/authorization?response_type=code&client_id=${encodeURIComponent(clientId)}&redirect_uri=${encRedirect}&scope=${encodeURIComponent('openid profile email')}&state=${encState}`;
  }
}
