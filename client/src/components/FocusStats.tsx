import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { useI18n } from '@/i18n';
import { focusWeek, type FocusRecord } from '@/lib/focusRules';

import { colors, scheme } from './theme';
import { AppText, Card, Row, StatTile } from './ui';

/** Culoarea barelor, verificată cu validatorul de paletă pe cardul fiecărei teme (luminozitate și contrast). */
const BAR = scheme === 'light' ? colors.cyan : '#2ea8e2';

/**
 * Focusul din săptămâna asta (luni–duminică), din sesiunile păstrate pe telefon: minutele pe zile, totalul și
 * câte sesiuni au reușit sau au picat. O singură serie, deci fără legendă; doar ziua cu cele mai multe minute are
 * eticheta cu valoarea, iar cititorul de ecran primește toate zilele.
 */
export function FocusStats({ history }: { history: readonly FocusRecord[] }) {
  const { t } = useI18n();
  // Săptămâna se citește la deschiderea ecranului (cine îl ține deschis peste miezul nopții de duminică o vede la revenire).
  const [now] = useState(() => Date.now());
  const week = focusWeek(history, now);
  const short = t('calendar.weekdays').split(',');
  const long = t('calendar.weekdaysLong').split(',');
  const best = Math.max(...week.days);

  return (
    <Card>
      <AppText variant="heading">{t('focus.statsTitle')}</AppText>
      <Row style={{ flexWrap: 'wrap', alignItems: 'stretch' }}>
        <StatTile label={t('focus.statsMinutes')} value={week.minutes} tone="info" icon="time-outline" />
        <StatTile label={t('focus.statsSucceeded')} value={week.succeeded} tone="success" icon="leaf-outline" />
        <StatTile label={t('focus.statsFailed')} value={week.failed} tone="warning" icon="close-circle-outline" />
      </Row>
      <View accessible accessibilityRole="image"
        accessibilityLabel={week.days.map((minutes, day) => `${long[day]}: ${t('focus.minutes', { count: minutes })}`).join(', ')}>
        <View style={styles.bars}>
          {week.days.map((minutes, day) => (
            <View key={day} style={styles.column}>
              <Text style={styles.value}>{minutes > 0 && minutes === best ? minutes : ''}</Text>
              {minutes > 0 ? <View style={[styles.bar, { height: `${Math.max(4, (minutes / best) * 80)}%` }]} /> : null}
            </View>
          ))}
        </View>
        <View style={styles.labels}>
          {short.map((name, day) => <Text key={day} style={styles.day}>{name}</Text>)}
        </View>
      </View>
      <AppText variant="small">{t('focus.statsHint')}</AppText>
    </Card>
  );
}

const styles = StyleSheet.create({
  bars: { flexDirection: 'row', gap: 6, height: 120, borderBottomWidth: 1, borderBottomColor: colors.border },
  // Fiecare coloană: valoarea (doar la ziua cu cele mai multe minute) deasupra unei bare subțiri lipite de axă.
  column: { flex: 1, alignItems: 'center', justifyContent: 'flex-end' },
  value: { color: colors.muted, fontSize: 11.5, fontWeight: '700', marginBottom: 2 },
  bar: { width: 14, backgroundColor: BAR, borderTopLeftRadius: 4, borderTopRightRadius: 4 },
  labels: { flexDirection: 'row', gap: 6, marginTop: 4 },
  day: { flex: 1, textAlign: 'center', color: colors.faint, fontSize: 11.5, fontWeight: '700' },
});
