import { describe, expect, it } from 'vitest';
import { planChange, rowKey, toApiRow, upsertSql, type DbRow, type SyncCtx } from '../src/sync';
import { predictCycle, summarize, todayIn } from '../src/cycle';

const NOW = '2026-12-01T12:00:00.000Z';

function ctx(role: 'owner' | 'partner' = 'owner', memberId = 'me'): SyncCtx {
  return { householdId: 'h1', memberId, role, now: NOW };
}

function dbDay(extra: Partial<DbRow> = {}): DbRow {
  return {
    id: 'h1:2026-11-30',
    household_id: 'h1',
    date: '2026-11-30',
    flow: 'moyen',
    vaginal_pain: null,
    symptoms: '["crampes"]',
    mood: null,
    note: null,
    updated_by: 'me',
    created_at: '2026-11-30T10:00:00.000Z',
    updated_at: '2026-11-30T10:00:00.000Z',
    deleted_at: null,
    rev: 2,
    ...extra,
  };
}

describe('planChange — cycle_days', () => {
  it('crée un jour avec un id dérivé de la date, auteur forcé', () => {
    const plan = planChange(
      { table: 'cycle_days', row: { date: '2026-12-01', flow: 'leger', updated_by: 'pirate', updated_at: '2026-12-01T11:00:00.000Z' } },
      null,
      ctx(),
    );
    expect(plan.result).toBe('ok');
    if (plan.result !== 'ok') return;
    expect(plan.row.id).toBe('h1:2026-12-01');
    expect(plan.row.updated_by).toBe('me');
    expect(plan.row.symptoms).toBe('[]');
    expect(plan.row.created_at).toBe('2026-12-01T11:00:00.000Z');
  });

  it('refuse toute écriture du cycle par le/la partenaire', () => {
    const plan = planChange({ table: 'cycle_days', row: { date: '2026-12-01', flow: 'leger', updated_at: NOW } }, null, ctx('partner'));
    expect(plan.result).toBe('rejected');
  });

  it('fusionne une écriture partielle avec la ligne existante', () => {
    const plan = planChange({ table: 'cycle_days', row: { date: '2026-11-30', mood: '😊', updated_at: NOW } }, dbDay(), ctx());
    expect(plan.result).toBe('ok');
    if (plan.result !== 'ok') return;
    expect(plan.row.flow).toBe('moyen');
    expect(plan.row.symptoms).toBe('["crampes"]');
    expect(plan.row.mood).toBe('😊');
  });

  it('last-write-wins : une écriture plus ancienne est refusée', () => {
    const plan = planChange(
      { table: 'cycle_days', row: { date: '2026-11-30', flow: null, updated_at: '2026-11-30T09:00:00.000Z' } },
      dbDay(),
      ctx(),
    );
    expect(plan.result).toBe('stale');
  });

  it('ramène un updated_at futur à l’heure serveur', () => {
    const plan = planChange({ table: 'cycle_days', row: { date: '2026-12-01', updated_at: '2030-01-01T00:00:00.000Z' } }, null, ctx());
    expect(plan.result === 'ok' && plan.row.updated_at).toBe(NOW);
  });

  it('valide flux, douleurs, symptômes et date', () => {
    const bad = [
      { date: '2026-02-30', updated_at: NOW },
      { date: '2026-12-01', flow: 'enorme', updated_at: NOW },
      { date: '2026-12-01', vaginal_pain: 'spotting', updated_at: NOW },
      { date: '2026-12-01', symptoms: 'crampes', updated_at: NOW },
      { date: '2026-12-01', symptoms: [''], updated_at: NOW },
      { date: '2026-12-01' },
    ];
    for (const row of bad) expect(planChange({ table: 'cycle_days', row }, null, ctx()).result).toBe('rejected');
  });

  it('refuse une ligne d’un autre espace', () => {
    const plan = planChange({ table: 'cycle_days', row: { date: '2026-11-30', updated_at: NOW } }, dbDay({ household_id: 'h2' }), ctx());
    expect(plan.result).toBe('rejected');
  });
});

describe('planChange — partner_notes', () => {
  const note = { id: 'n1', date: '2026-12-01', message: 'Courage ❤️', updated_at: NOW };

  it('le/la partenaire ajoute un mot doux, auteur forcé', () => {
    const plan = planChange({ table: 'partner_notes', row: { ...note, author_id: 'pirate' } }, null, ctx('partner', 'p1'));
    expect(plan.result === 'ok' && plan.row.author_id).toBe('p1');
  });

  it('seul·e l’auteur·ice modifie son mot', () => {
    const existing: DbRow = {
      ...note,
      household_id: 'h1',
      author_id: 'p1',
      created_at: NOW,
      updated_at: '2026-12-01T10:00:00.000Z',
      deleted_at: null,
    };
    expect(planChange({ table: 'partner_notes', row: { ...note, deleted_at: NOW } }, existing, ctx('owner')).result).toBe('rejected');
    expect(planChange({ table: 'partner_notes', row: { ...note, deleted_at: NOW } }, existing, ctx('partner', 'p1')).result).toBe('ok');
  });

  it('refuse un message vide', () => {
    expect(planChange({ table: 'partner_notes', row: { ...note, message: '  ' } }, null, ctx()).result).toBe('rejected');
  });
});

describe('utilitaires', () => {
  it('rowKey', () => {
    expect(rowKey({ table: 'cycle_days', row: { date: '2026-12-01' } }, 'h1')).toBe('h1:2026-12-01');
    expect(rowKey({ table: 'partner_notes', row: { id: 'abc-1' } }, 'h1')).toBe('abc-1');
    expect(rowKey({ table: 'lists', row: { id: 'x' } }, 'h1')).toBeNull();
  });

  it('toApiRow renvoie couple_id et un tableau de symptômes', () => {
    const api = toApiRow(dbDay());
    expect(api.couple_id).toBe('h1');
    expect(api.symptoms).toEqual(['crampes']);
    expect('rev' in api || 'household_id' in api).toBe(false);
  });

  it('upsert conditionnel sur updated_at et l’espace', () => {
    expect(upsertSql('cycle_days')).toContain('WHERE cycle_days.updated_at <= excluded.updated_at AND cycle_days.household_id = excluded.household_id');
  });
});

describe('résumé du cycle (Orbit)', () => {
  const flow = (dates: string[]) => dates.map((date) => ({ date, flow: 'moyen' }));
  const days = [
    ...flow(['2026-09-01', '2026-09-02', '2026-09-03', '2026-09-04']),
    ...flow(['2026-09-29', '2026-09-30', '2026-10-01', '2026-10-02']),
    ...flow(['2026-10-27', '2026-10-28', '2026-10-29', '2026-10-30']),
    { date: '2026-11-10', flow: 'spotting' },
  ];

  it('prédit les prochaines règles et l’ovulation', () => {
    const p = predictCycle(days);
    expect(p.lastPeriodStart).toBe('2026-10-27');
    expect(p.averageCycleLength).toBe(28);
    expect(p.averagePeriodLength).toBe(4);
    expect(p.nextPeriodStart).toBe('2026-11-24');
    expect(p.ovulationDate).toBe('2026-11-10');
  });

  it('phase et jour du cycle', () => {
    const p = predictCycle(days);
    expect(summarize(p, '2026-10-28')).toMatchObject({ phase: 'menstruation', cycle_day: 2 });
    expect(summarize(p, '2026-11-01').phase).toBe('folliculaire');
    expect(summarize(p, '2026-11-10').phase).toBe('ovulation');
    expect(summarize(p, '2026-11-15').phase).toBe('luteale');
    expect(summarize(p, '2026-11-26')).toMatchObject({ phase: 'retard', days_until_next_period: -2 });
  });

  it('sans données : rien d’inventé', () => {
    const s = summarize(predictCycle([]), '2026-12-01');
    expect(s.phase).toBeNull();
    expect(s.cycle_day).toBeNull();
    expect(s.next_period_start).toBeNull();
  });

  it('todayIn respecte le fuseau', () => {
    const at = new Date('2026-12-01T23:30:00Z');
    expect(todayIn('Europe/Paris', at)).toBe('2026-12-02');
    expect(todayIn('pas/un_fuseau', at)).toBe('2026-12-02');
  });
});
