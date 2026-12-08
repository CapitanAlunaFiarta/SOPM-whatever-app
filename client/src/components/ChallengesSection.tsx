import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { useI18n } from '@/i18n';
import { errorMessage } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { confirmAction } from '@/lib/dialogs';
import { isFriend, useChallengeAction, useChallenges, useCreateChallenge, useFriends } from '@/lib/queries';
import { CATEGORIES, type Category, type Challenge } from '@/lib/types';

import { Avatar } from './Avatar';
import { colors } from './theme';
import { AppText, Badge, Banner, Button, Card, ChipGroup, MultiChipGroup, Row, TextField } from './ui';

const ALL = 'ALL';
type CategoryChoice = Category | typeof ALL;
const CHOICES: readonly CategoryChoice[] = [ALL, ...CATEGORIES];

/** Provocările săptămânale (Social → Clasament): cine termină mai multe activități de luni până duminică. */
export function ChallengesSection() {
  const { t } = useI18n();
  const challenges = useChallenges();
  const [creating, setCreating] = useState(false);
  const list = challenges.data ?? [];
  return (
    <View style={{ gap: 8 }}>
      <Row style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
        <AppText variant="heading">{t('challenge.title')}</AppText>
        {creating ? null : <Button compact icon="flag-outline" title={t('challenge.new')} onPress={() => setCreating(true)} />}
      </Row>
      {challenges.error ? <Banner text={errorMessage(challenges.error)} /> : null}
      {creating ? <ChallengeForm onDone={() => setCreating(false)} /> : null}
      {!creating && list.length === 0 && !challenges.isLoading ? <AppText variant="small">{t('challenge.empty')}</AppText> : null}
      {list.map((challenge) => <ChallengeCard key={challenge.id} challenge={challenge} />)}
    </View>
  );
}

function ChallengeForm({ onDone }: { onDone: () => void }) {
  const { t } = useI18n();
  const friends = useFriends();
  const create = useCreateChallenge();
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState<CategoryChoice>(ALL);
  const [participants, setParticipants] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const names = (friends.data ?? []).filter(isFriend).map((friend) => friend.username);
  const suggestion = t(category === ALL ? 'challenge.suggestionAll' : `challenge.suggestion.${category}`);

  const submit = async () => {
    setError(null);
    if (participants.length === 0) {
      setError(t('challenge.pickFriends'));
      return;
    }
    try {
      await create.mutateAsync({ title: title.trim() || suggestion, category: category === ALL ? null : category, participants });
      onDone();
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  return (
    <Card style={{ borderColor: colors.indigo }}>
      {error ? <Banner text={error} onClose={() => setError(null)} /> : null}
      <AppText variant="muted">{t('challenge.howItWorks')}</AppText>
      <Text style={styles.label}>{t('challenge.what')}</Text>
      <ChipGroup options={CHOICES} value={category} onChange={setCategory}
        labels={Object.fromEntries(CHOICES.map((key) => [key, key === ALL ? t('challenge.allCategories') : t(`categoryShort.${key}`)]))} />
      <TextField label={t('challenge.name')} value={title} onChangeText={setTitle} placeholder={suggestion} maxLength={80} />
      <Text style={styles.label}>{t('challenge.who')}</Text>
      {names.length ? (
        <MultiChipGroup options={names} values={participants} onChange={(values) => setParticipants(values.slice(0, 9))}
          labels={Object.fromEntries(names.map((name) => [name, `@${name}`]))} />
      ) : <AppText variant="small">{t('challenge.noFriends')}</AppText>}
      <Row style={{ flexWrap: 'wrap' }}>
        <Button compact icon="flag" title={t('challenge.send')} loading={create.isPending} onPress={submit} />
        <Button compact variant="ghost" title={t('common.cancel')} onPress={onDone} />
      </Row>
    </Card>
  );
}

function ChallengeCard({ challenge }: { challenge: Challenge }) {
  const { t, tp, formatDate } = useI18n();
  const { user } = useAuth();
  const action = useChallengeAction();
  const [error, setError] = useState<string | null>(null);
  const run = async (kind: 'accept' | 'decline' | 'leave') => {
    if (kind === 'leave' && !(await confirmAction(t(challenge.myStatus === 'OWNER' ? 'challenge.deleteConfirm' : 'challenge.leaveConfirm'),
      challenge.title, t('common.yes')))) return;
    setError(null);
    try {
      await action.mutateAsync({ id: challenge.id, action: kind });
    } catch (e) {
      setError(errorMessage(e));
    }
  };
  const joined = challenge.members.filter((member) => member.status === 'ACCEPTED');
  const invited = challenge.members.filter((member) => member.status === 'INVITED');
  const winners = challenge.members.filter((member) => challenge.winners.includes(member.username));

  return (
    <Card>
      {error ? <Banner text={error} onClose={() => setError(null)} /> : null}
      <View style={{ gap: 4 }}>
        <AppText style={{ fontWeight: '800' }}>{challenge.title}</AppText>
        <Row style={{ flexWrap: 'wrap' }} gap={6}>
          <Badge icon="pricetag-outline" tone="accent"
            text={challenge.category ? t(`categoryShort.${challenge.category}`) : t('challenge.allCategories')} />
          <Badge icon="calendar-outline" tone={challenge.finished ? 'neutral' : 'info'}
            text={challenge.finished ? t('challenge.ended') : t('challenge.until', { date: formatDate(challenge.weekEnd, { absolute: true }) })} />
        </Row>
      </View>
      {challenge.finished ? (
        <AppText style={{ color: colors.amber, fontWeight: '800' }}>
          {winners.length ? t('challenge.winner', { names: winners.map((member) => member.fullName).join(', ') }) : t('challenge.noWinner')}
        </AppText>
      ) : null}
      {joined.map((member, index) => (
        <Row key={member.username} gap={10}>
          <Text style={[styles.position, index === 0 && member.score > 0 && { color: colors.amber }]}>{index + 1}</Text>
          <Avatar username={member.username} name={member.fullName} version={member.avatarVersion} size={30} />
          <AppText style={{ flex: 1 }}>{member.username === user?.username ? t('leaderboard.you', { name: member.fullName }) : member.fullName}</AppText>
          <AppText style={{ fontWeight: '800' }}>{tp('plural.activities', member.score)}</AppText>
        </Row>
      ))}
      {invited.length ? (
        <AppText variant="small">{t('challenge.waitingFor', { names: invited.map((member) => `@${member.username}`).join(', ') })}</AppText>
      ) : null}
      {challenge.myStatus === 'INVITED' ? (
        <>
          <AppText variant="muted">{t('challenge.invitedBy', { name: challenge.ownerName })}</AppText>
          <Row style={{ flexWrap: 'wrap' }}>
            <Button compact icon="checkmark" title={t('challenge.accept')} onPress={() => run('accept')} />
            <Button compact variant="ghost" title={t('group.decline')} onPress={() => run('decline')} />
          </Row>
        </>
      ) : (
        <Button compact variant="ghost" style={{ alignSelf: 'flex-start' }}
          title={challenge.myStatus === 'OWNER' ? t('challenge.delete') : t('challenge.leave')} onPress={() => run('leave')} />
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  label: { color: colors.muted, fontSize: 13, fontWeight: '700' },
  position: { width: 20, color: colors.muted, fontWeight: '900' },
});
