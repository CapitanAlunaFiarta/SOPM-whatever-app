import { View } from 'react-native';

import { colors } from '@/components/theme';
import { AppText, Badge, Row } from '@/components/ui';
import { useI18n } from '@/i18n';
import type { EvidenceMessage } from '@/lib/types';

/** Mesajele păstrate ca dovezi la un raport sau ban: unde au fost scrise, când, și care a fost raportat. */
export function EvidenceList({ items }: { items: EvidenceMessage[] }) {
  const { t, formatTime } = useI18n();
  if (items.length === 0) return <AppText variant="muted">{t('evidence.empty')}</AppText>;
  return (
    <View style={{ gap: 8 }}>
      {items.map((item, index) => (
        <View key={index} style={{ gap: 4, paddingLeft: 10, borderLeftWidth: 2, borderLeftColor: item.reported ? colors.red : colors.border }}>
          <Row style={{ flexWrap: 'wrap' }} gap={6}>
            <AppText variant="small">
              {item.title ? `${t(`report.kind.${item.place}`)} „${item.title}”` : t(`report.kind.${item.place}`)}
              {item.at ? ` · ${formatTime(item.at)}` : ''}
            </AppText>
            {item.reported ? <Badge text={t('evidence.reported')} tone="danger" icon="flag-outline" /> : null}
          </Row>
          <AppText>{item.text}</AppText>
        </View>
      ))}
    </View>
  );
}
