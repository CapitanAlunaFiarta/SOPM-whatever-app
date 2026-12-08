/** Reguli pure pentru sesiunile de focus (testabile fără telefon). */

export type FocusApp = { packageName: string; label: string };

export type FocusSession = {
  taskId: number;
  taskTitle: string;
  minutes: number;
  /** Momentele de început și de sfârșit, în milisecunde (ceasul telefonului). */
  startedAt: number;
  endsAt: number;
  apps: FocusApp[];
};

export type OpenedApp = { packageName: string; timestamp: number };

export type FocusOutcome =
  | { status: 'running'; remainingMs: number }
  | { status: 'failed'; app: string; afterMinutes: number }
  | { status: 'succeeded' };

export const FOCUS_DURATIONS = [15, 25, 45, 60] as const;

/**
 * Sesiunea pică dacă vreuna dintre aplicațiile urmărite a fost adusă în prim-plan între început și sfârșit;
 * altfel reușește când s-a terminat timpul și rulează până atunci.
 */
export function focusOutcome(session: FocusSession, opened: readonly OpenedApp[], now: number): FocusOutcome {
  const watched = new Map(session.apps.map((app) => [app.packageName, app.label]));
  const first = opened
    .filter((event) => watched.has(event.packageName) && event.timestamp >= session.startedAt && event.timestamp <= session.endsAt)
    .sort((a, b) => a.timestamp - b.timestamp)[0];
  if (first) {
    return {
      status: 'failed',
      app: watched.get(first.packageName) ?? first.packageName,
      afterMinutes: Math.max(0, Math.floor((first.timestamp - session.startedAt) / 60_000)),
    };
  }
  if (now >= session.endsAt) return { status: 'succeeded' };
  return { status: 'running', remainingMs: session.endsAt - now };
}

/** „12:05” pentru timpul rămas. */
export function formatRemaining(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000));
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
}

export function newSession(taskId: number, taskTitle: string, minutes: number, apps: FocusApp[], now: number): FocusSession {
  return { taskId, taskTitle, minutes, startedAt: now, endsAt: now + minutes * 60_000, apps };
}

/** O sesiune încheiată, păstrată pe telefon pentru statistici. */
export type FocusRecord = {
  startedAt: number;
  /** Cât a fost aleasă (15, 25, 45 sau 60) și câte minute ai stat concentrat până la final sau până a picat. */
  minutes: number;
  focusedMinutes: number;
  result: 'succeeded' | 'failed' | 'gaveUp';
};

export type FocusWeek = { minutes: number; succeeded: number; failed: number; days: number[] };

/** Ziua (miezul nopții, ora telefonului) unui moment. */
function midnight(time: number): Date {
  const day = new Date(time);
  day.setHours(0, 0, 0, 0);
  return day;
}

/**
 * Săptămâna curentă (luni–duminică, ora telefonului): minutele de focus pe fiecare zi, totalul și câte sesiuni au
 * reușit sau au picat (renunțarea se numără la picate).
 */
export function focusWeek(history: readonly FocusRecord[], now: number): FocusWeek {
  const monday = midnight(now);
  monday.setDate(monday.getDate() - ((monday.getDay() + 6) % 7));
  const week: FocusWeek = { minutes: 0, succeeded: 0, failed: 0, days: [0, 0, 0, 0, 0, 0, 0] };
  for (const record of history) {
    // Rotunjit: zilele de la trecerea la ora de vară/iarnă au 23 sau 25 de ore.
    const day = Math.round((midnight(record.startedAt).getTime() - monday.getTime()) / 86_400_000);
    if (day < 0 || day > 6) continue;
    week.days[day] += record.focusedMinutes;
    week.minutes += record.focusedMinutes;
    if (record.result === 'succeeded') week.succeeded += 1;
    else week.failed += 1;
  }
  return week;
}

/** Ce se păstrează când o sesiune se încheie. */
export function focusRecord(session: FocusSession, result: FocusRecord['result'], now: number): FocusRecord {
  const focusedMinutes = result === 'succeeded' ? session.minutes
    : Math.min(session.minutes, Math.max(0, Math.floor((Math.min(now, session.endsAt) - session.startedAt) / 60_000)));
  return { startedAt: session.startedAt, minutes: session.minutes, focusedMinutes, result };
}
