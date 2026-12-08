import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { View } from 'react-native';

import { Avatar } from '@/components/Avatar';
import { BadgeGrid } from '@/components/BadgeGrid';
import { ReportDialog } from '@/components/ChatParts';
import { AppText, Badge, Banner, Button, Card, EmptyState, Loading, Row, Screen, StatTile } from '@/components/ui';
import { useI18n } from '@/i18n';
import { errorMessage } from '@/lib/api';
import { confirmAction } from '@/lib/dialogs';
import { type FriendAction, useBlockAction, useFriendAction, useProfile } from '@/lib/queries';
import type { ReportTarget } from '@/lib/types';

/** Profilul public al cuiva (din chat, clasament sau lista de prieteni): streak, activități și prietenia cu el. */
export default function UserProfileScreen() {
  const { t, tp, formatDate } = useI18n();
  const { username = '' } = useLocalSearchParams<{ username: string }>();
  const name = username.replace(/^@/, '');
  const profile = useProfile(name);
  const action = useFriendAction();
  const block = useBlockAction();
  const [error, setError] = useState<string | null>(null);
  const [reporting, setReporting] = useState<ReportTarget | null>(null);

  if (profile.isLoading) return <Loading />;
  const person = profile.data;
  if (!person) {
    return (
      <Screen>
        <Card><EmptyState icon="person-outline" title={t('tabs.profile')} text={profile.error ? errorMessage(profile.error) : undefined} /></Card>
      </Screen>
    );
  }

  const run = async (kind: FriendAction) => {
    setError(null);
    try {
      await action.mutateAsync({ username: person.username, action: kind });
    } catch (e) {
      setError(errorMessage(e));
    }
  };
  const setBlocked = async (value: boolean) => {
    if (value && !(await confirmAction(t('block.confirm', { name: person.fullName }), t('block.explain'), t('block.action')))) return;
    setError(null);
    try {
      await block.mutateAsync({ username: person.username, block: value });
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  return (
    <Screen refreshing={profile.isRefetching} onRefresh={() => profile.refetch()}>
      <Stack.Screen options={{ title: person.fullName }} />
      {error ? <Banner text={error} onClose={() => setError(null)} /> : null}
      <Card>
        <Row gap={14}>
          <Avatar username={person.username} name={person.fullName} version={person.avatarVersion} size={64} />
          <View style={{ flex: 1, gap: 2 }}>
            <AppText variant="heading">{person.fullName}</AppText>
            <AppText variant="muted">@{person.username}</AppText>
          </View>
        </Row>
        {person.bio ? <AppText>{person.bio}</AppText> : null}
        <Row style={{ flexWrap: 'wrap' }} gap={6}>
          {person.role === 'ADMIN' ? <Badge text={t('role.admin')} tone="accent" /> : null}
          {person.memberSince ? (
            <Badge text={t('user.memberSince', { date: formatDate(person.memberSince, { absolute: true }) })} icon="calendar-outline" />
          ) : null}
          {person.lastActiveOn ? (
            <Badge text={t('profile.lastActive', { date: formatDate(person.lastActiveOn, { inline: true }) })} />
          ) : null}
          <Badge text={tp('plural.friends', person.friends)} icon="people-outline" />
        </Row>
      </Card>

      <Row style={{ flexWrap: 'wrap', alignItems: 'stretch' }}>
        <StatTile label={t('stats.streak')} value={`🔥 ${person.streak}`} hint={tp('plural.days', person.streak)} tone="warning" />
        <StatTile label={t('user.completed')} value={person.completed} hint={tp('plural.points', person.points)} tone="success"
          icon="checkmark-done-outline" />
        {person.bestStreak ? (
          <StatTile label={t('user.bestStreak')} value={person.bestStreak} hint={tp('plural.days', person.bestStreak)} tone="info"
            icon="trophy-outline" />
        ) : null}
      </Row>
      {person.badges ? <BadgeGrid badges={person.badges} showLocked={false} /> : null}

      <Card>
        {person.relation === 'BLOCKED' ? (
          <>
            <Badge text={t('block.blocked')} tone="danger" icon="ban-outline" />
            <AppText variant="muted">{t('block.explain')}</AppText>
            <Button variant="secondary" icon="lock-open-outline" title={t('block.unblock')} loading={block.isPending}
              onPress={() => setBlocked(false)} />
          </>
        ) : person.relation === 'SELF' ? (
          <>
            <AppText variant="muted">{t('user.self')}</AppText>
            <Button variant="secondary" icon="person-circle-outline" title={t('tabs.profile')} onPress={() => router.push('/profile')} />
          </>
        ) : person.relation === 'FRIEND' ? (
          <>
            <Badge text={t('user.friends')} tone="success" icon="checkmark-circle" />
            <Row style={{ flexWrap: 'wrap' }}>
              <Button compact icon="chatbubble-outline" title={t('dm.send')}
                onPress={() => router.push(`/chat/dm/${encodeURIComponent(person.username)}`)} />
              <Button compact variant="secondary" icon="hand-left-outline" title={t('favor.ask')}
                onPress={() => router.push({ pathname: '/favor/new', params: { friend: person.username } })} />
              <Button compact variant="ghost" title={t('user.removeFriend')} onPress={async () => {
                if (await confirmAction(t('friends.removeConfirm'), `@${person.username}`, t('common.delete'))) await run('remove');
              }} />
            </Row>
          </>
        ) : person.relation === 'INCOMING' ? (
          <>
            <AppText variant="muted">{t('user.incoming', { name: person.fullName })}</AppText>
            <Row style={{ flexWrap: 'wrap' }}>
              <Button compact icon="checkmark" title={t('group.accept')} loading={action.isPending} onPress={() => run('accept')} />
              <Button compact variant="ghost" title={t('group.decline')} onPress={() => run('decline')} />
            </Row>
          </>
        ) : person.relation === 'OUTGOING' ? (
          <Row style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
            <Badge text={t('user.requestSent')} icon="time-outline" tone="info" />
            <Button compact variant="ghost" title={t('activityCard.withdraw')} onPress={() => run('remove')} />
          </Row>
        ) : (
          <Button icon="person-add-outline" title={t('user.addFriend')} loading={action.isPending} onPress={() => run('request')} />
        )}
      </Card>
      {person.relation !== 'SELF' ? (
        <Row style={{ flexWrap: 'wrap', justifyContent: 'center' }}>
          {person.relation !== 'BLOCKED' ? (
            <Button compact variant="ghost" icon="ban-outline" title={t('block.action')} onPress={() => setBlocked(true)} />
          ) : null}
          <Button compact variant="ghost" icon="flag-outline" title={t('report.profile')}
            onPress={() => setReporting({ kind: 'USER', username: person.username })} />
        </Row>
      ) : null}
      <ReportDialog target={reporting} onClose={() => setReporting(null)} />
    </Screen>
  );
}
