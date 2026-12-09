import { router } from 'expo-router';
import { useMemo, useState } from 'react';
import { Modal, ScrollView, StyleSheet, View } from 'react-native';

import { colors } from '@/components/theme';
import { Avatar } from '@/components/Avatar';
import { EvidenceList } from '@/components/EvidenceList';
import { AppText, Badge, Banner, Button, Card, ChipGroup, EmptyState, Row, Screen, TextField, ToggleRow } from '@/components/ui';
import { useI18n } from '@/i18n';
import { errorMessage } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { confirmAction } from '@/lib/dialogs';
import { useAdminAction, useAdminReports, useAdminUsers, useReportEvidence, useResolveReport } from '@/lib/queries';
import { VERDICTS, type AdminReport, type AdminUser, type Verdict } from '@/lib/types';

export default function AdminScreen() {
  const { t, tp, formatTime } = useI18n();
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const users = useAdminUsers(isAdmin);
  const action = useAdminAction();
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [passwordFor, setPasswordFor] = useState<AdminUser | null>(null);
  const [evidenceFor, setEvidenceFor] = useState<number | null>(null);

  const visible = useMemo(() => (users.data ?? []).filter((item) =>
    `${item.fullName} ${item.username} ${item.email}`.toLowerCase().includes(query.trim().toLowerCase())), [users.data, query]);

  if (!isAdmin) {
    return <Screen title={t('tabs.admin')}><Card><EmptyState icon="lock-closed-outline" title={t('admin.forbidden')} /></Card></Screen>;
  }

  const run = async (target: AdminUser, kind: 'bonus-streak' | 'reset-freezes' | 'delete' | 'clear-profile' | 'unban') => {
    if (kind === 'delete' && !(await confirmAction(t('admin.deleteTitle'),
      t('admin.deleteText', { name: target.fullName, username: target.username }), t('common.delete')))) return;
    if (kind === 'unban' && !(await confirmAction(t('admin.unbanTitle'), t('admin.unbanText', { name: target.fullName }),
      t('admin.unban')))) return;
    if (kind === 'clear-profile' && !(await confirmAction(t('admin.clearProfileTitle'),
      t('admin.clearProfileText', { name: target.fullName }), t('admin.clearProfile')))) return;
    setError(null);
    try {
      await action.mutateAsync({ email: target.email, action: kind });
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  return (
    <Screen title={t('admin.title')} subtitle={tp('plural.accounts', users.data?.length ?? 0)} refreshing={users.isRefetching}
      onRefresh={() => users.refetch()}>
      {error || users.error ? <Banner text={error ?? errorMessage(users.error)} onClose={() => setError(null)} /> : null}
      <ReportsSection />
      <TextField value={query} onChangeText={setQuery} placeholder={t('admin.search')} autoCapitalize="none" />
      {visible.map((item) => (
        <Card key={item.id}>
          <Row style={{ justifyContent: 'space-between', alignItems: 'flex-start' }}>
            <Avatar username={item.username} name={item.fullName} version={item.avatarVersion} size={40} />
            <View style={{ flex: 1 }}>
              <AppText variant="heading">{item.fullName}</AppText>
              <AppText variant="muted">@{item.username} · {item.email}</AppText>
            </View>
            <Badge text={item.role === 'ADMIN' ? t('role.admin') : t('role.user')} tone={item.role === 'ADMIN' ? 'accent' : 'neutral'} />
          </Row>
          {item.bio ? <AppText variant="small">„{item.bio}”</AppText> : null}
          {item.ban ? (
            <View style={{ gap: 4 }}>
              <Badge tone="danger" icon="ban-outline" text={item.ban.until
                ? t('admin.bannedUntil', { date: formatTime(item.ban.until) }) : t('verdict.TOTAL')} />
              <AppText variant="small">{item.ban.reason}</AppText>
              {item.ban.evidence?.length ? (
                <>
                  <Button compact variant="ghost" icon={evidenceFor === item.id ? 'chevron-up' : 'chevron-down'}
                    title={t('admin.evidenceToggle', { count: item.ban.evidence.length })}
                    onPress={() => setEvidenceFor(evidenceFor === item.id ? null : item.id)} />
                  {evidenceFor === item.id ? <EvidenceList items={item.ban.evidence} /> : null}
                </>
              ) : null}
            </View>
          ) : null}
          <AppText variant="small">
            {t('admin.stats', {
              streak: item.streak, points: item.points, freezes: item.freezesLeft,
              biometrics: item.biometricEnabled ? t('common.yesLower') : t('common.noLower'),
            })}
          </AppText>
          <Row style={{ flexWrap: 'wrap' }} gap={8}>
            {item.ban ? (
              <Button compact variant="secondary" title={t('admin.unban')} icon="lock-open-outline" onPress={() => run(item, 'unban')} />
            ) : null}
            <Button compact variant="secondary" title={t('admin.bonusStreak')} onPress={() => run(item, 'bonus-streak')} />
            <Button compact variant="secondary" title={t('admin.resetFreezes')} onPress={() => run(item, 'reset-freezes')} />
            {item.email !== user?.email && (
              <>
                <Button compact variant="secondary" title={t('admin.newPassword')} icon="key-outline" onPress={() => setPasswordFor(item)} />
                {item.avatarVersion || item.bio ? (
                  <Button compact variant="secondary" title={t('admin.clearProfile')} icon="image-outline"
                    onPress={() => run(item, 'clear-profile')} />
                ) : null}
                <Button compact variant="ghost" title={t('admin.deleteAccount')} icon="trash-outline" onPress={() => run(item, 'delete')} />
              </>
            )}
          </Row>
        </Card>
      ))}
      <PasswordModal target={passwordFor} onClose={() => setPasswordFor(null)} />
    </Screen>
  );
}

/** Rapoartele deschise: ce s-a raportat, de cine și de ce; adminul decide (nevinovat, vinovat parțial, ban total). */
function ReportsSection() {
  const { t, formatTime } = useI18n();
  const reports = useAdminReports(true);
  const [deciding, setDeciding] = useState<AdminReport | null>(null);
  const open = reports.data ?? [];
  return (
    <Card>
      <AppText variant="heading">{t('admin.reports', { count: open.length })}</AppText>
      {open.length === 0 ? <AppText variant="muted">{t('admin.noReports')}</AppText> : null}
      {open.map((report) => (
        <View key={report.id} style={styles.report}>
          <Row style={{ flexWrap: 'wrap' }} gap={6}>
            <Badge text={t(`report.kind.${report.kind}`)} tone="info" />
            <Badge text={t(`report.reason.${report.reason}`)} tone="warning" icon="flag-outline" />
            <AppText variant="small">{formatTime(report.createdAt)}</AppText>
          </Row>
          <AppText variant="small">
            {t('admin.reportedBy', { reporter: report.reporter, reported: report.reported ?? '—' })}
          </AppText>
          {report.text ? <AppText>„{report.text}”</AppText> : null}
          <Row style={{ flexWrap: 'wrap' }} gap={8}>
            <Button compact icon="hammer-outline" title={t('admin.decide')} onPress={() => setDeciding(report)} />
            {report.reported ? (
              <Button compact variant="ghost" icon="person-outline" title={t('admin.openProfile')}
                onPress={() => router.push({ pathname: '/user/[username]', params: { username: report.reported! } })} />
            ) : null}
          </Row>
        </View>
      ))}
      <VerdictModal report={deciding} onClose={() => setDeciding(null)} />
    </Card>
  );
}

/** Decizia la un raport: una din cele 3 variante, zilele (la vinovat parțial) și motivul, pe care cel cu ban îl vede. */
function VerdictModal({ report, onClose }: { report: AdminReport | null; onClose: () => void }) {
  const { t } = useI18n();
  const resolve = useResolveReport();
  const evidence = useReportEvidence(report?.id);
  const [verdict, setVerdict] = useState<Verdict>('INNOCENT');
  const [days, setDays] = useState('7');
  const [note, setNote] = useState('');
  const [deleteMessage, setDeleteMessage] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const close = () => {
    setVerdict('INNOCENT');
    setDays('7');
    setNote('');
    setDeleteMessage(false);
    setError(null);
    onClose();
  };
  const submit = async () => {
    if (!report) return;
    try {
      await resolve.mutateAsync({ id: report.id, verdict, days: verdict === 'PARTIAL' ? Number(days) : undefined, note, deleteMessage });
      close();
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  return (
    <Modal visible={Boolean(report)} transparent animationType="fade" onRequestClose={close}>
      <View style={styles.backdrop}>
        <Card style={styles.dialog}>
          <AppText variant="heading">{t('admin.verdictTitle', { username: report?.reported ?? '—' })}</AppText>
          {error ? <Banner text={error} /> : null}
          {report?.reported ? (
            <>
              <AppText variant="label">{t('admin.evidence', { username: report.reported })}</AppText>
              <ScrollView style={styles.evidence} nestedScrollEnabled>
                {evidence.data ? <EvidenceList items={evidence.data} />
                  : <AppText variant="muted">{evidence.error ? errorMessage(evidence.error) : t('common.loading')}</AppText>}
              </ScrollView>
            </>
          ) : null}
          {/* Fără un cont raportat (ex. autorul și-a șters contul) nu are cine primi ban. */}
          <ChipGroup options={report?.reported ? VERDICTS : (['INNOCENT'] as const)} value={verdict} onChange={setVerdict}
            labels={{ INNOCENT: t('verdict.INNOCENT'), PARTIAL: t('verdict.PARTIAL'), TOTAL: t('verdict.TOTAL') }} />
          <AppText variant="small">{t(`verdict.${verdict}Hint`)}</AppText>
          {verdict === 'PARTIAL' ? (
            <TextField label={t('admin.banDays')} value={days} onChangeText={setDays} keyboardType="number-pad" maxLength={3} />
          ) : null}
          <TextField label={t('admin.verdictNote')} value={note} onChangeText={setNote} multiline maxLength={500} />
          {report?.messageExists ? (
            <ToggleRow label={t('admin.deleteReported')} value={deleteMessage} onChange={setDeleteMessage} icon="trash-outline" />
          ) : null}
          <Row style={{ justifyContent: 'flex-end' }}>
            <Button compact variant="ghost" title={t('common.cancel')} onPress={close} />
            <Button compact title={t('admin.applyVerdict')} loading={resolve.isPending} onPress={submit} />
          </Row>
        </Card>
      </View>
    </Modal>
  );
}

function PasswordModal({ target, onClose }: { target: AdminUser | null; onClose: () => void }) {
  const { t } = useI18n();
  const action = useAdminAction();
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);

  const submit = async () => {
    if (!target) return;
    if (password.length < 12) {
      setError(t('password.tooShort'));
      return;
    }
    try {
      await action.mutateAsync({ email: target.email, action: 'password', newPassword: password });
      setPassword('');
      setError(null);
      onClose();
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  return (
    <Modal visible={Boolean(target)} transparent animationType="fade" onRequestClose={onClose}>
      <View style={styles.backdrop}>
        <Card style={styles.dialog}>
          <AppText variant="heading">{t('admin.passwordFor', { username: target?.username ?? '' })}</AppText>
          <AppText variant="small">{t('admin.passwordNote')}</AppText>
          {error ? <Banner text={error} /> : null}
          <TextField value={password} onChangeText={setPassword} secureTextEntry placeholder={t('password.minPlaceholder')} autoFocus />
          <Row style={{ justifyContent: 'flex-end' }}>
            <Button compact variant="ghost" title={t('common.cancel')} onPress={() => { setPassword(''); setError(null); onClose(); }} />
            <Button compact title={t('common.save')} loading={action.isPending} onPress={submit} />
          </Row>
        </Card>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.65)', alignItems: 'center', justifyContent: 'center', padding: 20 },
  dialog: { width: '100%', maxWidth: 420, borderColor: colors.indigo },
  report: { gap: 6, paddingTop: 10, borderTopWidth: 1, borderTopColor: colors.border },
  evidence: { maxHeight: 220 },
});
