// Logique pure de la sync (aucun accès D1 ici, testée par test/sync.test.ts) :
// validation/normalisation d'une écriture envoyée par un appareil, règles
// d'accès (espace, rôle titulaire/partenaire, champs figés) et arbitrage
// last-write-wins.

export type Table = 'cycle_days' | 'partner_notes';
export const TABLES: readonly Table[] = ['cycle_days', 'partner_notes'];

export type Role = 'owner' | 'partner';

type ColumnKind =
  | 'id'
  | 'date'
  | 'flow'
  | 'pain'
  | 'stringArray'
  | 'nullableShortText'
  | 'nullableLongText'
  | 'longText'
  | 'iso'
  | 'nullableIso';

const SPECS: Record<Table, Record<string, ColumnKind>> = {
  cycle_days: {
    date: 'date',
    flow: 'flow',
    vaginal_pain: 'pain',
    symptoms: 'stringArray',
    mood: 'nullableShortText',
    note: 'nullableLongText',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
  partner_notes: {
    id: 'id',
    date: 'date',
    message: 'longText',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
};

// Colonnes stockées (hors household_id et rev, ajoutés à part).
export const COLUMNS: Record<Table, string[]> = {
  cycle_days: ['id', 'date', 'flow', 'vaginal_pain', 'symptoms', 'mood', 'note', 'updated_by', 'created_at', 'updated_at', 'deleted_at'],
  partner_notes: ['id', 'date', 'author_id', 'message', 'created_at', 'updated_at', 'deleted_at'],
};

const DEFAULTS: Record<Table, Record<string, unknown>> = {
  cycle_days: { flow: null, vaginal_pain: null, symptoms: '[]', mood: null, note: null, deleted_at: null },
  partner_notes: { deleted_at: null },
};

// Colonnes qu'une mise à jour ne peut jamais changer (reprises de la ligne existante).
const FROZEN: Record<Table, string[]> = {
  cycle_days: ['date', 'created_at'],
  partner_notes: ['date', 'author_id', 'created_at'],
};

const FLOWS = new Set(['spotting', 'leger', 'moyen', 'abondant']);
const PAINS = new Set(['leger', 'moyen', 'abondant']);
const MAX_SHORT_TEXT = 100;
const MAX_LONG_TEXT = 5000;
const MAX_SYMPTOMS = 50;

export type DbRow = Record<string, unknown> & { id: string; household_id: string; updated_at: string };

export interface Change {
  table: string;
  row: unknown;
}

export type ChangeResult = 'ok' | 'stale' | 'rejected';

export interface SyncCtx {
  householdId: string;
  memberId: string;
  role: Role;
  // Heure serveur (ISO) : un updated_at dans le futur (horloge du téléphone en
  // avance) y est ramené, sinon cette ligne gagnerait tous les conflits.
  now: string;
}

export type Plan =
  | { result: 'ok'; table: Table; row: DbRow }
  | { result: Exclude<ChangeResult, 'ok'>; table: Table | null; id: string | null; reason: string };

export function isTable(value: unknown): value is Table {
  return typeof value === 'string' && (TABLES as readonly string[]).includes(value);
}

export function isValidDate(value: unknown): value is string {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}

function normalizeIso(value: unknown): string | null {
  if (typeof value !== 'string' || value.length > 40) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

// undefined = valeur invalide.
function coerce(kind: ColumnKind, value: unknown): unknown {
  switch (kind) {
    case 'id':
      return typeof value === 'string' && /^[A-Za-z0-9_-]{1,64}$/.test(value) ? value : undefined;
    case 'date':
      return isValidDate(value) ? value : undefined;
    case 'flow':
      if (value === null) return null;
      return typeof value === 'string' && FLOWS.has(value) ? value : undefined;
    case 'pain':
      if (value === null) return null;
      return typeof value === 'string' && PAINS.has(value) ? value : undefined;
    case 'stringArray':
      if (
        !Array.isArray(value) ||
        value.length > MAX_SYMPTOMS ||
        !value.every((v) => typeof v === 'string' && v.length > 0 && v.length <= MAX_SHORT_TEXT)
      ) {
        return undefined;
      }
      return JSON.stringify(value);
    case 'nullableShortText':
      if (value === null) return null;
      return typeof value === 'string' && value.length <= MAX_SHORT_TEXT ? value : undefined;
    case 'nullableLongText':
      if (value === null) return null;
      return typeof value === 'string' && value.length <= MAX_LONG_TEXT ? value : undefined;
    case 'longText':
      return typeof value === 'string' && value.trim().length > 0 && value.length <= MAX_LONG_TEXT ? value : undefined;
    case 'iso':
      return normalizeIso(value) ?? undefined;
    case 'nullableIso':
      if (value === null) return null;
      return normalizeIso(value) ?? undefined;
  }
}

/**
 * Id serveur de la ligne visée (null si la demande est illisible) : pour un
 * jour de cycle, il découle de la date (un seul jour par date et par espace).
 */
export function rowKey(change: Change, householdId: string): string | null {
  if (!isTable(change?.table) || !change.row || typeof change.row !== 'object') return null;
  const row = change.row as Record<string, unknown>;
  if (change.table === 'cycle_days') return isValidDate(row.date) ? `${householdId}:${row.date}` : null;
  return (coerce('id', row.id) as string | undefined) ?? null;
}

function reject(table: Table | null, id: string | null, reason: string, result: Exclude<ChangeResult, 'ok'> = 'rejected'): Plan {
  return { result, table, id, reason };
}

/**
 * Décide du sort d'une écriture. `existing` : ligne actuelle (en base, ou déjà
 * modifiée plus haut dans le même lot), null si absente. Une écriture peut ne
 * porter que certains champs : les autres sont repris de la ligne existante.
 * L'écriture réelle reste conditionnée en SQL (updated_at) : deux lots
 * concurrents ne peuvent pas faire gagner le plus ancien.
 */
export function planChange(change: Change, existing: DbRow | null, ctx: SyncCtx): Plan {
  if (!isTable(change?.table)) return reject(null, null, 'table inconnue');
  const table = change.table;
  if (!change.row || typeof change.row !== 'object') return reject(table, null, 'ligne invalide');
  const incoming = change.row as Record<string, unknown>;
  const id = rowKey(change, ctx.householdId);
  if (!id) return reject(table, null, table === 'cycle_days' ? 'date invalide' : 'id invalide');

  if (existing && existing.household_id !== ctx.householdId) return reject(table, id, 'ligne d’un autre espace');
  if (table === 'cycle_days' && ctx.role !== 'owner') return reject(table, id, 'seule la titulaire modifie le cycle');

  const sanitized: Record<string, unknown> = {};
  for (const [column, kind] of Object.entries(SPECS[table])) {
    if (!(column in incoming)) continue;
    const value = coerce(kind, incoming[column]);
    if (value === undefined) return reject(table, id, `colonne ${column} invalide`);
    sanitized[column] = value;
  }
  if (!sanitized.updated_at) return reject(table, id, 'updated_at manquant');
  if ((sanitized.updated_at as string) > ctx.now) sanitized.updated_at = ctx.now;

  const merged: Record<string, unknown> = { ...DEFAULTS[table], ...(existing ?? {}), ...sanitized, id };
  if (existing) {
    for (const column of FROZEN[table]) merged[column] = existing[column];
  } else {
    if (!merged.created_at) merged.created_at = merged.updated_at;
    if (table === 'partner_notes') merged.author_id = ctx.memberId;
  }
  if (table === 'cycle_days') merged.updated_by = ctx.memberId;
  merged.household_id = ctx.householdId;

  if (!isValidDate(merged.date)) return reject(table, id, 'date manquante');
  if (table === 'partner_notes') {
    if (typeof merged.message !== 'string' || merged.message.trim() === '') return reject(table, id, 'message vide');
    if (existing && existing.author_id !== ctx.memberId) return reject(table, id, 'seul·e l’auteur·ice modifie ce mot');
  }

  if (existing && existing.updated_at > (merged.updated_at as string)) {
    return reject(table, id, 'version serveur plus récente', 'stale');
  }
  return { result: 'ok', table, row: merged as DbRow };
}

// INSERT ou mise à jour conditionnelle (last-write-wins atomique), avec la
// révision courante du compteur global (incrémenté en tête de lot).
export function upsertSql(table: Table): string {
  const cols = [...COLUMNS[table], 'household_id'];
  const updates = [...cols.filter((c) => c !== 'id'), 'rev'].map((c) => `${c} = excluded.${c}`).join(', ');
  return (
    `INSERT INTO ${table} (${cols.join(', ')}, rev) ` +
    `VALUES (${cols.map(() => '?').join(', ')}, (SELECT rev FROM sync_state WHERE id = 1)) ` +
    `ON CONFLICT(id) DO UPDATE SET ${updates} ` +
    `WHERE ${table}.updated_at <= excluded.updated_at AND ${table}.household_id = excluded.household_id`
  );
}

export function upsertValues(table: Table, row: DbRow): unknown[] {
  return [...COLUMNS[table], 'household_id'].map((c) => row[c] ?? null);
}

function parseSymptoms(value: unknown): string[] {
  try {
    const parsed: unknown = JSON.parse(typeof value === 'string' ? value : '[]');
    return Array.isArray(parsed) ? parsed.filter((v): v is string => typeof v === 'string') : [];
  } catch {
    return [];
  }
}

// Ligne telle que l'app la manipule (mêmes champs que l'ancienne API Supabase :
// couple_id, symptoms en tableau), sans colonnes internes.
export function toApiRow(row: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(row)) {
    if (key === 'rev') continue;
    if (key === 'household_id') out.couple_id = value;
    else if (key === 'symptoms') out.symptoms = parseSymptoms(value);
    else out[key] = value;
  }
  return out;
}
