import { Ionicons } from '@expo/vector-icons';
import { useEffect } from 'react';
import { View } from 'react-native';

import { EvidenceList } from '@/components/EvidenceList';
import { colors } from '@/components/theme';
import { AppText, Button, Card, Screen } from '@/components/ui';
import { useI18n } from '@/i18n';
import { useAuth } from '@/lib/auth';
import { useMe } from '@/lib/queries';

/**
 * Singurul ecran al unui cont cu ban: motivul și perioada, plus deconectarea. Contul se reverifică în fiecare
 * minut; când ban-ul se termină sau îl scoate adminul, aplicația revine singură la Acasă.
 */
export default function BanScreen() {
  const { t, tp, formatTime } = useI18n();
  const { user, signOut } = useAuth();
  const { refetch } = useMe(60_000);
  // Venit aici după un 403, ban-ul nu are încă dovezile: le aducem imediat din /users/me.
  useEffect(() => {
    refetch();
  }, [refetch]);
  const ban = user?.ban;
  if (!ban) return null;
  const days = ban.until ? Math.round((Date.parse(ban.until) - Date.parse(ban.since)) / 86_400_000) : 0;
  return (
    <Screen title={t('ban.title')} subtitle={t('ban.subtitle')}>
      <Card>
        <View style={{ alignItems: 'center' }}>
          <Ionicons name="ban-outline" size={44} color={colors.red} />
        </View>
        <AppText variant="label">{t('ban.reason')}</AppText>
        <AppText>{ban.reason}</AppText>
        <AppText variant="label">{t('ban.period')}</AppText>
        <AppText style={{ fontWeight: '700' }}>
          {ban.until ? t('ban.until', { days: tp('plural.days', days), date: formatTime(ban.until) }) : t('ban.permanent')}
        </AppText>
        <AppText variant="muted">{t(ban.until ? 'ban.untilHint' : 'ban.permanentHint')}</AppText>
      </Card>
      {ban.evidence?.length ? (
        <Card>
          <AppText variant="label">{t('ban.evidence')}</AppText>
          <EvidenceList items={ban.evidence} />
        </Card>
      ) : null}
      <Button title={t('common.signOut')} variant="secondary" icon="log-out-outline" onPress={signOut} />
    </Screen>
  );
}
