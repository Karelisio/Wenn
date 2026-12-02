import { createContext, useCallback, useContext, useState, type ReactNode } from "react";
import { api } from "../lib/api";
import { clearAllDuoCaches } from "../lib/backup";
import { clearAllPendingMutations, countAllPendingMutations } from "../lib/offlineQueue";
import { removeLocalKeysWithPrefix } from "../lib/localStore";
import { clearWidgets } from "../lib/widgetSync";

/**
 * Appareil appairé à un espace Duo (plus de compte ni d'e-mail) : jeton Bearer
 * aléatoire délivré par le Worker, gardé dans le stockage privé de l'app.
 */
export interface DeviceSession {
  token: string;
  memberId: string;
  householdId: string;
  role: "owner" | "partner";
}

/** Thème choisi à partir d'une image (iOS / web), propre à cet appareil. */
export interface DuoTheme {
  theme_image_url: string | null;
  theme_seed_color: string | null;
}

interface AuthContextValue {
  session: DeviceSession | null;
  user: { id: string } | null;
  loading: boolean;
  /** Pourquoi l'appareil a été délié (affiché sur l'écran d'appairage). */
  unlinkedMessage: string | null;
  createSpace: (name: string) => Promise<{ error: string | null }>;
  joinWithCode: (code: string) => Promise<{ error: string | null }>;
  signOut: () => Promise<void>;
  /** Oublie l'appareil localement (jeton refusé par le serveur, espace quitté). */
  forgetDevice: (message: string | null) => void;
  theme: DuoTheme;
  setTheme: (theme: DuoTheme) => void;
}

const SESSION_KEY = "wenn-device-session";
const THEME_KEY = "wenn-duo-theme";

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

function readJson<T>(key: string): T | null {
  try {
    const raw = localStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T) : null;
  } catch {
    return null;
  }
}

function readSession(): DeviceSession | null {
  const s = readJson<Partial<DeviceSession>>(SESSION_KEY);
  return s && typeof s.token === "string" && typeof s.memberId === "string" && typeof s.householdId === "string"
    ? { token: s.token, memberId: s.memberId, householdId: s.householdId, role: s.role === "owner" ? "owner" : "partner" }
    : null;
}

function writeJson(key: string, value: unknown) {
  try {
    if (value === null) localStorage.removeItem(key);
    else localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // stockage indisponible : la session ne survivra pas au redémarrage
  }
}

// Restes de l'ancienne connexion Supabase (jeton de session « sb-... »).
removeLocalKeysWithPrefix("sb-");

/** Tout ce que l'espace partagé a laissé sur le téléphone. */
function wipeLocalSpace() {
  clearAllDuoCaches();
  clearAllPendingMutations();
  clearWidgets();
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<DeviceSession | null>(readSession);
  const [unlinkedMessage, setUnlinkedMessage] = useState<string | null>(null);
  const [theme, setThemeState] = useState<DuoTheme>(
    () => readJson<DuoTheme>(THEME_KEY) ?? { theme_image_url: null, theme_seed_color: null }
  );

  const saveSession = useCallback((next: DeviceSession | null) => {
    writeJson(SESSION_KEY, next);
    setSession(next);
  }, []);

  async function pair(path: string, body: unknown) {
    const { data, error } = await api<{ token: string; member_id: string; household_id: string; role: "owner" | "partner" }>(
      "POST",
      path,
      { body }
    );
    if (error || !data) return { error: error ?? "Réponse vide du serveur" };
    setUnlinkedMessage(null);
    saveSession({ token: data.token, memberId: data.member_id, householdId: data.household_id, role: data.role });
    return { error: null };
  }

  const createSpace = (name: string) => pair("/pair/create", { name: name.trim() || "Notre cycle" });
  const joinWithCode = (code: string) => pair("/pair/join", { code: code.replace(/\s/g, "") });

  const forgetDevice = useCallback(
    (message: string | null) => {
      wipeLocalSpace();
      saveSession(null);
      setUnlinkedMessage(message);
    },
    [saveSession]
  );

  async function signOut() {
    // Écritures faites hors ligne pas encore envoyées : elles sont effacées avec le
    // reste, donc perdues. On prévient avant.
    const pending = countAllPendingMutations();
    if (
      pending > 0 &&
      !window.confirm(
        pending > 1
          ? `${pending} modifications pas encore envoyées seront perdues. Délier cet appareil quand même ?`
          : "1 modification pas encore envoyée sera perdue. Délier cet appareil quand même ?"
      )
    ) {
      return;
    }
    // Hors ligne, le jeton reste valable côté serveur mais n'existe plus nulle part.
    if (session) await api("DELETE", "/device", { token: session.token });
    forgetDevice(null);
  }

  function setTheme(next: DuoTheme) {
    writeJson(THEME_KEY, next);
    setThemeState(next);
  }

  return (
    <AuthContext.Provider
      value={{
        session,
        user: session ? { id: session.memberId } : null,
        loading: false,
        unlinkedMessage,
        createSpace,
        joinWithCode,
        signOut,
        forgetDevice,
        theme,
        setTheme,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth doit être utilisé dans AuthProvider");
  return ctx;
}
