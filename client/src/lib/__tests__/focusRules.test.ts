/// <reference types="jest" />
import { focusOutcome, focusRecord, focusWeek, formatRemaining, newSession } from '../focusRules';

const START = Date.UTC(2026, 10, 28, 9, 0, 0);
const session = newSession(7, 'Învăț pentru examen', 25, [
  { packageName: 'com.instagram.android', label: 'Instagram' },
  { packageName: 'com.zhiliaoapp.musically', label: 'TikTok' },
], START);

describe('focusOutcome', () => {
  it('rulează cât timp nu s-a deschis nimic și nu s-a terminat timpul', () => {
    expect(focusOutcome(session, [], START + 10 * 60_000)).toEqual({ status: 'running', remainingMs: 15 * 60_000 });
  });

  it('reușește la final dacă nu s-a deschis nicio aplicație urmărită', () => {
    const other = [{ packageName: 'com.android.chrome', timestamp: START + 60_000 }];
    expect(focusOutcome(session, other, session.endsAt)).toEqual({ status: 'succeeded' });
  });

  it('pică la prima aplicație urmărită deschisă în timpul sesiunii', () => {
    const opened = [
      { packageName: 'com.zhiliaoapp.musically', timestamp: START + 20 * 60_000 },
      { packageName: 'com.instagram.android', timestamp: START + 7 * 60_000 + 30_000 },
    ];
    expect(focusOutcome(session, opened, START + 30 * 60_000)).toEqual({ status: 'failed', app: 'Instagram', afterMinutes: 7 });
  });

  it('nu contează deschiderile dinainte de început sau de după final', () => {
    const opened = [
      { packageName: 'com.instagram.android', timestamp: START - 1000 },
      { packageName: 'com.instagram.android', timestamp: session.endsAt + 1000 },
    ];
    expect(focusOutcome(session, opened, session.endsAt + 2000)).toEqual({ status: 'succeeded' });
  });
});

describe('formatRemaining', () => {
  it('minute și secunde, rotunjit în sus', () => {
    expect(formatRemaining(25 * 60_000)).toBe('25:00');
    expect(formatRemaining(61_001)).toBe('01:02');
    expect(formatRemaining(-5)).toBe('00:00');
  });
});

describe('focusWeek', () => {
  // Ora telefonului: constructorul local, ca testul să nu depindă de fusul orar al mașinii.
  const at = (day: number, hour = 10) => new Date(2026, 11, day, hour).getTime();
  const tuesday = at(8, 18);

  it('adună minutele pe zilele săptămânii curente și numără reușitele și picatele', () => {
    const week = focusWeek([
      { startedAt: at(6), minutes: 25, focusedMinutes: 25, result: 'succeeded' },
      { startedAt: at(7, 23), minutes: 25, focusedMinutes: 25, result: 'succeeded' },
      { startedAt: at(8, 9), minutes: 45, focusedMinutes: 12, result: 'failed' },
      { startedAt: at(8, 15), minutes: 15, focusedMinutes: 3, result: 'gaveUp' },
      { startedAt: at(14), minutes: 60, focusedMinutes: 60, result: 'succeeded' },
    ], tuesday);
    expect(week).toEqual({ minutes: 40, succeeded: 1, failed: 2, days: [25, 15, 0, 0, 0, 0, 0] });
  });

  it('o sesiune picată păstrează minutele de până atunci, una reușită pe toate', () => {
    const started = newSession(1, 'x', 25, [], at(8, 9));
    expect(focusRecord(started, 'succeeded', started.endsAt + 5000).focusedMinutes).toBe(25);
    expect(focusRecord(started, 'failed', started.startedAt + 7 * 60_000 + 30_000).focusedMinutes).toBe(7);
    expect(focusRecord(started, 'gaveUp', started.startedAt + 90 * 60_000).focusedMinutes).toBe(25);
  });
});
