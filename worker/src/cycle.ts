// Prédiction du cycle côté Worker, pour le résumé Orbit. Mêmes règles que
// src/lib/cyclePredictions.ts de l'app (le smoke-test de l'app compare les
// deux) : sans dépendance, sur des dates « aaaa-mm-jj » en jours entiers.

export interface FlowDay {
  date: string;
  flow: string | null;
}

export interface Prediction {
  lastPeriodStart: string | null;
  nextPeriodStart: string | null;
  ovulationDate: string | null;
  fertileWindowStart: string | null;
  fertileWindowEnd: string | null;
  averageCycleLength: number;
  averagePeriodLength: number;
}

export type Phase = 'menstruation' | 'folliculaire' | 'ovulation' | 'luteale' | 'retard';

export interface CycleSummary {
  today: string;
  phase: Phase | null;
  cycle_day: number | null;
  next_period_start: string | null;
  days_until_next_period: number | null;
  last_period_start: string | null;
  average_cycle_length: number;
  average_period_length: number;
  ovulation_date: string | null;
  fertile_window_start: string | null;
  fertile_window_end: string | null;
}

const DAY_MS = 86_400_000;

function toDayNumber(date: string): number {
  const [y, m, d] = date.split('-').map(Number);
  return Math.round(Date.UTC(y, m - 1, d) / DAY_MS);
}

function fromDayNumber(n: number): string {
  return new Date(n * DAY_MS).toISOString().slice(0, 10);
}

function isPeriodFlow(day: FlowDay): boolean {
  return day.flow === 'leger' || day.flow === 'moyen' || day.flow === 'abondant';
}

function median(values: number[]): number {
  const sorted = [...values].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
}

export function predictCycle(days: FlowDay[], fallbackCycleLength = 28, fallbackPeriodLength = 5): Prediction {
  const flowDays = days.filter(isPeriodFlow).map((d) => toDayNumber(d.date)).sort((a, b) => a - b);

  const starts: number[] = [];
  const periodLengths: number[] = [];
  let run = 0;
  flowDays.forEach((day, i) => {
    if (i === 0 || day - flowDays[i - 1] > 1) starts.push(day);
    run++;
    const next = flowDays[i + 1];
    if (next === undefined || next - day > 1) {
      periodLengths.push(run);
      run = 0;
    }
  });

  const cycleLengths: number[] = [];
  for (let i = 1; i < starts.length; i++) {
    const length = starts[i] - starts[i - 1];
    if (length >= 15 && length <= 60) cycleLengths.push(length);
  }
  const recent = cycleLengths.slice(-6);
  const averageCycleLength = recent.length ? Math.round(median(recent)) : fallbackCycleLength;
  const averagePeriodLength = periodLengths.length
    ? Math.round(periodLengths.reduce((a, b) => a + b, 0) / periodLengths.length)
    : fallbackPeriodLength;

  const last = starts.length ? starts[starts.length - 1] : null;
  if (last === null) {
    return {
      lastPeriodStart: null,
      nextPeriodStart: null,
      ovulationDate: null,
      fertileWindowStart: null,
      fertileWindowEnd: null,
      averageCycleLength,
      averagePeriodLength,
    };
  }
  const next = last + averageCycleLength;
  const ovulation = next - 14;
  return {
    lastPeriodStart: fromDayNumber(last),
    nextPeriodStart: fromDayNumber(next),
    ovulationDate: fromDayNumber(ovulation),
    fertileWindowStart: fromDayNumber(ovulation - 5),
    fertileWindowEnd: fromDayNumber(ovulation + 1),
    averageCycleLength,
    averagePeriodLength,
  };
}

/** Date du jour « aaaa-mm-jj » dans le fuseau donné (Europe/Paris si invalide). */
export function todayIn(tz: string, now = new Date()): string {
  const format = (timeZone: string) =>
    new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(now);
  try {
    return format(tz);
  } catch {
    return format('Europe/Paris');
  }
}

export function summarize(p: Prediction, today: string): CycleSummary {
  const t = toDayNumber(today);
  let phase: Phase | null = null;
  let cycleDay: number | null = null;
  if (p.lastPeriodStart && p.nextPeriodStart && p.fertileWindowStart && p.fertileWindowEnd) {
    const day = t - toDayNumber(p.lastPeriodStart) + 1;
    if (day >= 1) {
      cycleDay = day;
      if (day <= p.averagePeriodLength) phase = 'menstruation';
      else if (t < toDayNumber(p.fertileWindowStart)) phase = 'folliculaire';
      else if (t <= toDayNumber(p.fertileWindowEnd)) phase = 'ovulation';
      else if (t < toDayNumber(p.nextPeriodStart)) phase = 'luteale';
      else phase = 'retard';
    }
  }
  return {
    today,
    phase,
    cycle_day: cycleDay,
    next_period_start: p.nextPeriodStart,
    days_until_next_period: p.nextPeriodStart ? toDayNumber(p.nextPeriodStart) - t : null,
    last_period_start: p.lastPeriodStart,
    average_cycle_length: p.averageCycleLength,
    average_period_length: p.averagePeriodLength,
    ovulation_date: p.ovulationDate,
    fertile_window_start: p.fertileWindowStart,
    fertile_window_end: p.fertileWindowEnd,
  };
}
