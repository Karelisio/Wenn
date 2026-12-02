// Envoi FCM HTTP v1 avec le compte de service Firebase (secret Worker
// FCM_SERVICE_ACCOUNT, JSON complet) : JWT RS256 signé via WebCrypto,
// échangé contre un jeton OAuth2 (gardé en cache dans l'isolate).

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

let cachedToken: { value: string; expiresAt: number; email: string } | null = null;

const encoder = new TextEncoder();

function base64url(bytes: ArrayBuffer | Uint8Array): string {
  let bin = '';
  for (const b of new Uint8Array(bytes)) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function importPrivateKey(pem: string): Promise<CryptoKey> {
  const contents = pem
    .replace(/-----BEGIN PRIVATE KEY-----/, '')
    .replace(/-----END PRIVATE KEY-----/, '')
    .replace(/\s/g, '');
  const raw = Uint8Array.from(atob(contents), (c) => c.charCodeAt(0));
  return crypto.subtle.importKey('pkcs8', raw, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
}

export function parseServiceAccount(json: string | undefined): ServiceAccount | null {
  if (!json) return null;
  try {
    const sa = JSON.parse(json) as Partial<ServiceAccount>;
    if (!sa.project_id || !sa.client_email || !sa.private_key) return null;
    return sa as ServiceAccount;
  } catch {
    return null;
  }
}

async function getAccessToken(sa: ServiceAccount): Promise<string> {
  if (cachedToken && cachedToken.email === sa.client_email && cachedToken.expiresAt > Date.now() + 60_000) {
    return cachedToken.value;
  }
  const now = Math.floor(Date.now() / 1000);
  const header = base64url(encoder.encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = base64url(
    encoder.encode(
      JSON.stringify({
        iss: sa.client_email,
        scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token',
        iat: now,
        exp: now + 3600,
      }),
    ),
  );
  const unsigned = `${header}.${claims}`;
  const key = await importPrivateKey(sa.private_key);
  const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, encoder.encode(unsigned));
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: `grant_type=${encodeURIComponent('urn:ietf:params:oauth:grant-type:jwt-bearer')}&assertion=${unsigned}.${base64url(signature)}`,
  });
  if (!res.ok) throw new Error(`Échange OAuth2 échoué : HTTP ${res.status} ${await res.text()}`);
  const data = (await res.json()) as { access_token: string; expires_in: number };
  cachedToken = { value: data.access_token, expiresAt: Date.now() + data.expires_in * 1000, email: sa.client_email };
  return data.access_token;
}

export interface FcmSendResult {
  ok: boolean;
  status: number;
  errorCode?: string;
}

interface FcmErrorBody {
  error?: { status?: string; details?: { '@type'?: string; errorCode?: string }[] };
}

const FCM_ERROR_TYPE = 'type.googleapis.com/google.firebase.fcm.v1.FcmError';

// Message data-only (pas de clé notification) : réveil silencieux, pas de
// popup, pas de permission POST_NOTIFICATIONS à demander.
export async function sendFcmData(
  sa: ServiceAccount,
  token: string,
  data: Record<string, string>,
  collapseKey: string,
): Promise<FcmSendResult> {
  const accessToken = await getAccessToken(sa);
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${accessToken}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ message: { token, data, android: { priority: 'high', collapse_key: collapseKey } } }),
  });
  if (res.ok) return { ok: true, status: res.status };
  const body = (await res.json().catch(() => null)) as FcmErrorBody | null;
  const details = Array.isArray(body?.error?.details) ? body.error.details : [];
  const fcmError = details.find((d) => d?.['@type'] === FCM_ERROR_TYPE && typeof d.errorCode === 'string');
  return { ok: false, status: res.status, errorCode: fcmError?.errorCode ?? body?.error?.status };
}

// Jeton à oublier : appareil désinstallé / jeton remplacé.
export function isStaleToken(result: FcmSendResult): boolean {
  return result.status === 404 || result.errorCode === 'UNREGISTERED';
}
