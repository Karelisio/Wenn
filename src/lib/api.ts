/**
 * Client du Worker Wenn (Cloudflare Worker + D1). Comme supabase-js avant lui,
 * il ne lève jamais : `{ data, error, status }`, avec status 0 quand le réseau
 * manque (l'appelant garde alors la copie locale et met l'écriture en file).
 */
export const API_URL = ((import.meta.env.VITE_API_URL as string | undefined) || "https://wenn-api.karelisio.workers.dev").replace(
  /\/$/,
  ""
);

export const OFFLINE_MESSAGE = "Pas de connexion internet. Vérifie le réseau puis réessaie.";

export interface ApiResult<T> {
  data: T | null;
  error: string | null;
  status: number;
}

const TIMEOUT_MS = 20_000;

export async function api<T>(
  method: "GET" | "POST" | "PUT" | "DELETE",
  path: string,
  options: { token?: string | null; body?: unknown } = {}
): Promise<ApiResult<T>> {
  if (typeof navigator !== "undefined" && !navigator.onLine) return { data: null, error: OFFLINE_MESSAGE, status: 0 };
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    const res = await fetch(`${API_URL}${path}`, {
      method,
      headers: {
        ...(options.body !== undefined ? { "Content-Type": "application/json" } : {}),
        ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
      },
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal,
    });
    const payload = (await res.json().catch(() => null)) as (T & { error?: string }) | null;
    if (!res.ok) return { data: null, error: payload?.error ?? `Erreur serveur (HTTP ${res.status})`, status: res.status };
    return { data: payload, error: null, status: res.status };
  } catch {
    return { data: null, error: OFFLINE_MESSAGE, status: 0 };
  } finally {
    clearTimeout(timer);
  }
}

export function isNetworkError(result: { status: number }): boolean {
  return result.status === 0;
}
