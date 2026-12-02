import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { App } from "@capacitor/app";
import { api, isNetworkError, OFFLINE_MESSAGE, type ApiResult } from "../lib/api";
import { useAuth } from "./AuthContext";
import { CycleDataContext, type CycleDataValue } from "./CycleDataContext";
import { saveDuoCache, loadDuoCache } from "../lib/backup";
import { enqueueMutation, getPendingMutations, removeMutation, type MutationPayload, type QueuedMutation } from "../lib/offlineQueue";
import { startPush } from "../lib/push";
import type { Couple, CycleDay, FlowIntensity, PartnerNote } from "../types";

type CycleFields = Partial<Pick<CycleDay, "flow" | "vaginal_pain" | "symptoms" | "mood" | "note">>;

interface SpaceInfo {
  member_id: string;
  role: "owner" | "partner";
  couple: Couple;
  notifications_days_before: number;
  orbit_linked: boolean;
}

interface SyncResponse {
  results: ("ok" | "stale" | "rejected")[];
  rows: { cycle_days: CycleDay[]; partner_notes: PartnerNote[] };
  conflicts: { cycle_days: CycleDay[]; partner_notes: PartnerNote[] };
  cursor: number;
  space: SpaceInfo;
}

/** Copie serveur (sans les écritures en attente, réappliquées par-dessus à l'affichage). */
interface Base {
  couple: Couple;
  cycleDays: CycleDay[];
  partnerNotes: PartnerNote[];
  cursor: number;
}

interface CoupleContextValue {
  couple: Couple | null;
  role: "owner" | "partner" | null;
  hasPartner: boolean;
  orbitLinked: boolean;
  cycleDays: CycleDay[];
  partnerNotes: PartnerNote[];
  loading: boolean;
  /** Échec du chargement sans copie locale à afficher (DuoGate propose alors de réessayer). */
  loadError: string | null;
  offline: boolean;
  pendingSyncCount: number;
  notificationsDaysBefore: number | null;
  leaveCouple: () => Promise<{ error: string | null }>;
  renameCouple: (name: string) => Promise<{ error: string | null }>;
  setNotificationsDaysBefore: (days: number) => Promise<{ error: string | null }>;
  createPairingCode: (forMe: boolean) => Promise<{ code: string | null; error: string | null }>;
  linkOrbit: () => Promise<{ token: string | null; error: string | null }>;
  unlinkOrbit: () => Promise<{ error: string | null }>;
  upsertCycleDay: (date: string, fields: CycleFields) => Promise<{ error: string | null }>;
  addPartnerNote: (date: string, message: string) => Promise<{ error: string | null }>;
  reload: () => Promise<void>;
}

const CoupleContext = createContext<CoupleContextValue | undefined>(undefined);

const UNLINKED_MESSAGE =
  "Cet appareil n'est plus lié à l'espace (supprimé, quitté ou délié depuis un autre appareil). Rejoins-le avec un nouveau code.";
const MAX_BATCH = 200;

/** Applique des champs au jour `date` (ligne créée si absente), liste triée par date. */
function mergeCycleDay(days: CycleDay[], date: string, fields: CycleFields, coupleId: string, userId: string, at: string): CycleDay[] {
  const exists = days.some((d) => d.date === date);
  const next = exists
    ? days.map((d) => (d.date === date ? { ...d, ...fields, updated_at: at } : d))
    : [
        ...days,
        {
          id: `local-${date}`,
          couple_id: coupleId,
          date,
          flow: null,
          vaginal_pain: null,
          symptoms: [],
          mood: null,
          note: null,
          updated_by: userId,
          created_at: at,
          updated_at: at,
          ...fields,
        } as CycleDay,
      ];
  return next.sort((a, b) => a.date.localeCompare(b.date));
}

/**
 * Réapplique, par-dessus la copie serveur, les écritures encore en file : l'écran
 * montre tout de suite ce qui a été saisi, même hors ligne.
 */
function withPendingMutations(
  days: CycleDay[],
  notes: PartnerNote[],
  queue: QueuedMutation[],
  coupleId: string,
  userId: string
): { days: CycleDay[]; notes: PartnerNote[] } {
  for (const mutation of queue) {
    if (mutation.type === "upsertCycleDay") {
      days = mergeCycleDay(days, mutation.date, mutation.fields, coupleId, userId, mutation.createdAt);
    } else {
      notes = [
        ...notes,
        {
          id: `local-${mutation.id}`,
          couple_id: coupleId,
          date: mutation.date,
          author_id: userId,
          message: mutation.message,
          created_at: mutation.createdAt,
        },
      ];
    }
  }
  return { days, notes };
}

/** Écriture en file → modification envoyée au Worker (updated_at = heure de la saisie). */
function toChange(m: QueuedMutation) {
  return m.type === "upsertCycleDay"
    ? { table: "cycle_days", row: { date: m.date, ...m.fields, updated_at: m.createdAt } }
    : {
        table: "partner_notes",
        row: { id: m.id, date: m.date, message: m.message, created_at: m.createdAt, updated_at: m.createdAt },
      };
}

/** Fusionne les lignes reçues (et les versions serveur des écritures refusées) dans la copie. */
function applyRows(base: Base | null, data: SyncResponse, full: boolean): Base {
  const days = new Map<string, CycleDay>(full || !base ? [] : base.cycleDays.map((d) => [d.date, d]));
  for (const row of [...data.rows.cycle_days, ...data.conflicts.cycle_days]) {
    if (row.deleted_at) days.delete(row.date);
    else days.set(row.date, row);
  }
  const notes = new Map<string, PartnerNote>(full || !base ? [] : base.partnerNotes.map((n) => [n.id, n]));
  for (const row of [...data.rows.partner_notes, ...data.conflicts.partner_notes]) {
    if (row.deleted_at) notes.delete(row.id);
    else notes.set(row.id, row);
  }
  return {
    couple: data.space.couple,
    cycleDays: [...days.values()].sort((a, b) => a.date.localeCompare(b.date)),
    partnerNotes: [...notes.values()].sort((a, b) => a.date.localeCompare(b.date) || a.created_at.localeCompare(b.created_at)),
    cursor: data.cursor,
  };
}

function localTimeZone(): string | undefined {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone;
  } catch {
    return undefined;
  }
}

export function CoupleProvider({ children }: { children: ReactNode }) {
  const { session, forgetDevice } = useAuth();
  if (!session) throw new Error("CoupleProvider sans appareil appairé");
  const { token, memberId, householdId } = session;

  const [base, setBase] = useState<Base | null>(() => {
    const cached = loadDuoCache(memberId);
    return cached?.couple
      ? { couple: cached.couple, cycleDays: cached.cycleDays, partnerNotes: cached.partnerNotes, cursor: cached.cursor ?? 0 }
      : null;
  });
  const baseRef = useRef(base);
  const [space, setSpace] = useState<SpaceInfo | null>(null);
  const [queue, setQueue] = useState<QueuedMutation[]>(() => getPendingMutations(householdId));
  const [loading, setLoading] = useState(base === null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [offline, setOffline] = useState(false);
  const runningRef = useRef<Promise<void> | null>(null);
  const againRef = useRef(false);

  const refreshQueue = useCallback(() => setQueue(getPendingMutations(householdId)), [householdId]);

  /** Jeton refusé (espace supprimé, appareil délié) : rien ne reste sur le téléphone. */
  const checkUnlinked = useCallback(
    (result: ApiResult<unknown>) => {
      if (result.status !== 401) return false;
      forgetDevice(UNLINKED_MESSAGE);
      return true;
    },
    [forgetDevice]
  );

  /**
   * Un aller-retour de sync : envoie (au plus 200) écritures en file, reçoit tout
   * ce qui a changé depuis le curseur. Renvoie true s'il reste des écritures à
   * envoyer. Une écriture envoyée est toujours réglée par la réponse (acceptée,
   * plus ancienne que le serveur, ou refusée) : elle sort de la file ; sans
   * réponse (réseau), elle y reste, rien n'est perdu.
   */
  const syncOnce = useCallback(async (): Promise<boolean> => {
    const batch = getPendingMutations(householdId).slice(0, MAX_BATCH);
    const current = baseRef.current;
    const since = current?.cursor ?? 0;
    const result = await api<SyncResponse>("POST", "/sync", {
      token,
      body: { since, changes: batch.map(toChange), tz: localTimeZone() },
    });
    if (checkUnlinked(result)) return false;
    if (result.error || !result.data) {
      if (isNetworkError(result)) setOffline(true);
      if (!baseRef.current) setLoadError(result.error ?? OFFLINE_MESSAGE);
      return false;
    }
    batch.forEach((m) => removeMutation(householdId, m.id));
    const next = applyRows(current, result.data, since === 0);
    baseRef.current = next;
    setBase(next);
    saveDuoCache(memberId, next);
    setSpace(result.data.space);
    setOffline(false);
    setLoadError(null);
    refreshQueue();
    return batch.length === MAX_BATCH && getPendingMutations(householdId).length > 0;
  }, [householdId, memberId, token, checkUnlinked, refreshQueue]);

  // Une seule sync à la fois ; une demande pendant qu'elle tourne en relance une
  // juste après (elle contiendra la dernière écriture).
  const syncNow = useCallback((): Promise<void> => {
    if (runningRef.current) {
      againRef.current = true;
      return runningRef.current;
    }
    const run = (async () => {
      try {
        do {
          againRef.current = false;
          while (await syncOnce()) {
            // reste des écritures en file : lot suivant
          }
        } while (againRef.current);
      } catch {
        // filet de sécurité : jamais bloqué sur « Chargement... »
      } finally {
        runningRef.current = null;
        setLoading(false);
      }
    })();
    runningRef.current = run;
    return run;
  }, [syncOnce]);

  useEffect(() => {
    void syncNow();
  }, [syncNow]);

  // Retour du réseau, retour au premier plan, push FCM de l'autre téléphone.
  useEffect(() => {
    const handleOnline = () => void syncNow();
    window.addEventListener("online", handleOnline);
    const appListener = App.addListener("appStateChange", ({ isActive }) => {
      if (isActive) void syncNow();
    });
    const stopPush = startPush(
      (fcmToken) => void api("PUT", "/device/fcm", { token, body: { fcm_token: fcmToken } }),
      () => void syncNow()
    );
    return () => {
      window.removeEventListener("online", handleOnline);
      void appListener.then((handle) => handle.remove());
      stopPush();
    };
  }, [syncNow, token]);

  const role = space?.role ?? session.role;

  const { days: cycleDays, notes: partnerNotes } = useMemo(
    () =>
      base ? withPendingMutations(base.cycleDays, base.partnerNotes, queue, householdId, memberId) : { days: [], notes: [] },
    [base, queue, householdId, memberId]
  );

  function queueWrite(mutation: MutationPayload) {
    enqueueMutation(householdId, mutation);
    refreshQueue();
    void syncNow();
    return { error: null };
  }

  async function upsertCycleDay(date: string, fields: CycleFields) {
    if (role !== "owner") return { error: "Seule la titulaire peut modifier le cycle" };
    return queueWrite({ type: "upsertCycleDay", date, fields });
  }

  async function addPartnerNote(date: string, message: string) {
    return queueWrite({ type: "addPartnerNote", date, message });
  }

  async function call<T>(method: "GET" | "POST" | "PUT" | "DELETE", path: string, body?: unknown) {
    const result = await api<T>(method, path, { token, body });
    checkUnlinked(result);
    return result;
  }

  function updateCouple(couple: Couple) {
    const current = baseRef.current;
    if (!current) return;
    const next = { ...current, couple };
    baseRef.current = next;
    setBase(next);
    saveDuoCache(memberId, next);
  }

  async function leaveCouple() {
    const result = await call("POST", "/leave");
    if (result.error) return { error: result.error };
    forgetDevice(null);
    return { error: null };
  }

  async function renameCouple(name: string) {
    const trimmed = name.trim();
    if (!trimmed) return { error: "Le nom ne peut pas être vide" };
    const result = await call<SpaceInfo>("PUT", "/couple", { name: trimmed });
    if (result.error || !result.data) return { error: result.error };
    setSpace(result.data);
    updateCouple(result.data.couple);
    return { error: null };
  }

  async function setNotificationsDaysBefore(days: number) {
    const result = await call<SpaceInfo>("PUT", "/me", { notifications_days_before: days });
    if (result.error || !result.data) return { error: result.error };
    setSpace(result.data);
    return { error: null };
  }

  async function createPairingCode(forMe: boolean) {
    const result = await call<{ code: string }>("POST", "/pair/code", { for_me: forMe });
    return { code: result.data?.code ?? null, error: result.error };
  }

  async function linkOrbit() {
    const result = await call<{ token: string }>("POST", "/orbit/link");
    if (result.data) setSpace((s) => (s ? { ...s, orbit_linked: true } : s));
    return { token: result.data?.token ?? null, error: result.error };
  }

  async function unlinkOrbit() {
    const result = await call("DELETE", "/orbit/link");
    if (!result.error) setSpace((s) => (s ? { ...s, orbit_linked: false } : s));
    return { error: result.error };
  }

  const couple = base?.couple ?? null;
  const hasPartner = role === "partner" || !!couple?.has_partner;

  const cycleDataValue: CycleDataValue = {
    mode: "duo",
    coupleName: couple?.name ?? "",
    role,
    canEdit: role === "owner",
    averageCycleLength: couple?.average_cycle_length ?? 28,
    averagePeriodLength: couple?.average_period_length ?? 5,
    notificationsDaysBefore: space?.notifications_days_before ?? null,
    cycleDays,
    partnerNotes,
    loading,
    offline,
    pendingSyncCount: queue.length,
    upsertCycleDay,
    addPartnerNote,
  };

  return (
    <CoupleContext.Provider
      value={{
        couple,
        role,
        hasPartner,
        orbitLinked: space?.orbit_linked ?? false,
        cycleDays,
        partnerNotes,
        loading,
        loadError,
        offline,
        pendingSyncCount: queue.length,
        notificationsDaysBefore: space?.notifications_days_before ?? null,
        leaveCouple,
        renameCouple,
        setNotificationsDaysBefore,
        createPairingCode,
        linkOrbit,
        unlinkOrbit,
        upsertCycleDay,
        addPartnerNote,
        reload: syncNow,
      }}
    >
      <CycleDataContext.Provider value={cycleDataValue}>{children}</CycleDataContext.Provider>
    </CoupleContext.Provider>
  );
}

export function useCouple() {
  const ctx = useContext(CoupleContext);
  if (!ctx) throw new Error("useCouple doit être utilisé dans CoupleProvider");
  return ctx;
}

export type { FlowIntensity };
