import { router } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { useI18n } from '@/i18n';
import { errorMessage } from '@/lib/api';
import { localDate } from '@/lib/dates';
import { currentPosition } from '@/lib/location';
import { isFriend, useFriends, useSaveTask } from '@/lib/queries';
import { chosenWeekdays, isValidRepeat, MAX_REPEAT } from '@/lib/recurrence';
import { CATEGORIES, DEFAULT_CATEGORY, DEFAULT_COORDS, PRIORITIES, type RepeatUnit, type Task, type TaskInput } from '@/lib/types';

import { DateField } from './DateField';
import { LocationPicker } from './LocationPicker';
import { isValidRadius, RADIUS_MIN, RadiusPicker } from './RadiusPicker';
import { repeatLabel } from './TaskCard';
import { colors } from './theme';
import { AppText, Banner, Button, Card, ChipGroup, IconButton, MultiChipGroup, Row, Segmented, TextField, ToggleRow } from './ui';

const RADIUS_OPTIONS = [50, 100, 150, 300, 500, 1000] as const;
const WEEKDAYS = ['0', '1', '2', '3', '4', '5', '6'] as const;
const MAX_STEPS = 20;

function initialInput(task?: Task): TaskInput {
  if (task) {
    const { title, category, priority, dueDate, isRecurring, requiresLocation, latitude, longitude, radius, requiresBiometrics } = task;
    return {
      title, category, priority, dueDate, isRecurring, requiresLocation, requiresBiometrics,
      description: task.description ?? '', repeatEvery: task.repeatEvery ?? 1, repeatUnit: task.repeatUnit ?? 'DAY',
      repeatDays: task.repeatDays ?? 0, steps: (task.steps ?? []).map((step) => step.title),
      // Cei care au refuzat nu sunt bifați; dacă îi bifezi din nou, primesc o invitație nouă.
      participants: (task.participants ?? []).filter((person) => person.status !== 'DECLINED').map((person) => person.username),
      latitude: latitude || DEFAULT_COORDS.latitude, longitude: longitude || DEFAULT_COORDS.longitude, radius: radius || 150,
    };
  }
  return {
    title: '', description: '', category: DEFAULT_CATEGORY, priority: 'Medium', dueDate: localDate(), isRecurring: false,
    repeatEvery: 1, repeatUnit: 'DAY', repeatDays: 0, steps: [],
    requiresLocation: false, ...DEFAULT_COORDS, radius: 150, requiresBiometrics: false, participants: [],
  };
}

/** Formular comun pentru crearea și editarea unei activități (telefon și web). */
export function TaskForm({ task }: { task?: Task }) {
  const { t, tp } = useI18n();
  const [input, setInput] = useState<TaskInput>(() => initialInput(task));
  // Textul din câmpul „la fiecare N”, ca să poată fi gol cât timp scrii.
  const [everyText, setEveryText] = useState(() => String(task?.repeatEvery ?? 1));
  const [error, setError] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);
  const save = useSaveTask();
  const friends = useFriends();
  const set = <K extends keyof TaskInput>(key: K, value: TaskInput[K]) => setInput((current) => ({ ...current, [key]: value }));
  const weekdayNames = t('calendar.weekdaysLong').split(',');

  const locateMe = async () => {
    setLocating(true);
    try {
      const position = await currentPosition();
      setInput((current) => ({ ...current, latitude: position.latitude, longitude: position.longitude }));
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setLocating(false);
    }
  };

  const submit = async () => {
    setError(null);
    if (!input.title.trim()) {
      setError(t('form.titleRequired'));
      return;
    }
    if (input.requiresLocation && !isValidRadius(input.radius)) {
      setError(t('form.radiusInvalid'));
      return;
    }
    if (input.isRecurring && !isValidRepeat(input.repeatEvery, input.repeatUnit)) {
      setError(t('form.repeatInvalid', { days: MAX_REPEAT.DAY, weeks: MAX_REPEAT.WEEK }));
      return;
    }
    // Fără locație raza nu contează, dar serverul o vrea validă.
    const radius = isValidRadius(input.radius) ? input.radius : 150;
    try {
      await save.mutateAsync({
        id: task?.id,
        input: {
          ...input, radius, title: input.title.trim(), description: input.description.trim(),
          steps: input.steps.map((step) => step.trim()).filter(Boolean),
          repeatDays: input.isRecurring && input.repeatUnit === 'WEEK' ? input.repeatDays : 0,
          // O activitate care nu se repetă păstrează valorile implicite.
          ...(input.isRecurring ? {} : { repeatEvery: 1, repeatUnit: 'DAY' as RepeatUnit }),
        },
      });
      if (router.canGoBack()) router.back();
      else router.replace('/tasks');
    } catch (e) {
      setError(errorMessage(e));
    }
  };

  // Prietenii actuali, plus cei deja în activitate (invitați sau intrați din comunitate, chiar dacă nu sunteți prieteni).
  const declined = new Set((task?.participants ?? []).filter((person) => person.status === 'DECLINED').map((person) => person.username));
  const friendOptions = Array.from(new Set([
    ...(friends.data ?? []).filter(isFriend).map((friend) => friend.username), ...input.participants, ...declined,
  ]));

  return (
    <View style={{ gap: 14 }}>
      {error ? <Banner text={error} onClose={() => setError(null)} /> : null}
      <Card>
        <TextField label={t('form.title')} value={input.title} onChangeText={(value) => set('title', value)}
          placeholder={t('form.titlePlaceholder')} maxLength={255} autoFocus={!task} />
        <TextField label={t('form.description')} value={input.description} onChangeText={(value) => set('description', value)}
          placeholder={t('form.descriptionPlaceholder')} maxLength={2000} multiline />
        <Text style={styles.label}>{t('form.category')}</Text>
        <ChipGroup options={CATEGORIES} value={input.category} onChange={(value) => set('category', value)}
          labels={Object.fromEntries(CATEGORIES.map((key) => [key, t(`category.${key}`)]))} />
        <Text style={styles.label}>{t('form.priority')}</Text>
        <ChipGroup options={PRIORITIES} value={input.priority} onChange={(value) => set('priority', value)}
          labels={Object.fromEntries(PRIORITIES.map((key) => [key, t(`priority.${key}`)]))} />
        <DateField label={t('form.dueDate')} value={input.dueDate} onChange={(value) => set('dueDate', value)} />
      </Card>

      <Card>
        <Text style={styles.label}>{t('steps.formTitle')}</Text>
        {input.steps.map((step, index) => (
          // Pașii noi nu au încă id; câmpurile sunt controlate, deci cheia după poziție e sigură.
          <Row key={index} gap={8}>
            <View style={{ flex: 1 }}>
              <TextField value={step} placeholder={t('steps.placeholder')} maxLength={200}
                accessibilityLabel={t('steps.item', { number: index + 1 })}
                onChangeText={(value) => set('steps', input.steps.map((item, position) => (position === index ? value : item)))} />
            </View>
            <IconButton icon="close" label={t('steps.remove', { number: index + 1 })}
              onPress={() => set('steps', input.steps.filter((_, position) => position !== index))} />
          </Row>
        ))}
        {input.steps.length < MAX_STEPS ? (
          <Button compact variant="secondary" icon="add" title={t('steps.add')} style={{ alignSelf: 'flex-start' }}
            onPress={() => set('steps', [...input.steps, ''])} />
        ) : null}
        <AppText variant="small">{t('steps.hint')}</AppText>
      </Card>

      <Card>
        <ToggleRow icon="repeat" label={t('form.repeat')} description={t('form.repeatHint')}
          value={input.isRecurring} onChange={(value) => set('isRecurring', value)} />
        {input.isRecurring && (
          <View style={{ gap: 8 }}>
            <Row style={{ flexWrap: 'wrap' }}>
              <Text style={styles.label}>{t('form.repeatEvery')}</Text>
              <TextField value={everyText} keyboardType="number-pad" maxLength={3} style={{ width: 72, textAlign: 'center' }}
                accessibilityLabel={t('form.repeatCount')}
                onChangeText={(value) => {
                  const digits = value.replace(/[^0-9]/g, '');
                  setEveryText(digits);
                  set('repeatEvery', digits ? Number(digits) : 0);
                }} />
              <View style={{ flex: 1, minWidth: 150 }}>
                <Segmented<RepeatUnit> value={input.repeatUnit} onChange={(value) => set('repeatUnit', value)}
                  options={[{ value: 'DAY', label: t('form.repeatDays') }, { value: 'WEEK', label: t('form.repeatWeeks') }]} />
              </View>
            </Row>
            {input.repeatUnit === 'WEEK' ? (
              <>
                <Text style={styles.label}>{t('form.repeatOnDays')}</Text>
                <MultiChipGroup options={WEEKDAYS} values={chosenWeekdays(input.repeatDays).map(String)}
                  onChange={(values) => set('repeatDays', values.reduce((mask, value) => mask | (1 << Number(value)), 0))}
                  labels={Object.fromEntries(WEEKDAYS.map((day) => [day, weekdayNames[Number(day)]]))} />
              </>
            ) : null}
            <AppText variant="small">
              {!isValidRepeat(input.repeatEvery, input.repeatUnit)
                ? t('form.repeatInvalid', { days: MAX_REPEAT.DAY, weeks: MAX_REPEAT.WEEK })
                : input.repeatUnit === 'WEEK' && input.repeatDays
                  ? t('form.repeatOnDaysPreview', { label: repeatLabel(t, tp, input) })
                  : tp(input.repeatUnit === 'WEEK' ? 'plural.repeatPreviewWeeks' : 'plural.repeatPreviewDays', input.repeatEvery)}
            </AppText>
          </View>
        )}
        <ToggleRow icon="finger-print" label={t('form.biometricsToggle')} description={t('form.biometricsHint')}
          value={input.requiresBiometrics} onChange={(value) => set('requiresBiometrics', value)} />
        <ToggleRow icon="location-outline" label={t('form.locationToggle')} description={t('form.locationHint')}
          value={input.requiresLocation} onChange={(value) => {
            set('requiresLocation', value);
            // Pinul pornește de la locația curentă, dacă nu a fost deja ales.
            if (value && input.latitude === DEFAULT_COORDS.latitude && input.longitude === DEFAULT_COORDS.longitude) {
              void locateMe();
            }
          }} />
        {input.requiresLocation && (
          <View style={{ gap: 10 }}>
            <LocationPicker value={{ latitude: input.latitude, longitude: input.longitude }}
              radius={isValidRadius(input.radius) ? input.radius : RADIUS_MIN}
              onChange={(value) => setInput((current) => ({ ...current, ...value }))} />
            <Row style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
              <Text style={{ color: colors.muted, fontSize: 12.5 }}>
                {input.latitude.toFixed(5)}, {input.longitude.toFixed(5)}
              </Text>
              <Button compact variant="secondary" title={t('form.myLocation')} icon="locate" loading={locating} onPress={locateMe} />
            </Row>
            <Text style={styles.label}>{t('form.radius')}</Text>
            <RadiusPicker presets={RADIUS_OPTIONS} value={input.radius} onChange={(value) => set('radius', value)} />
          </View>
        )}
      </Card>

      {friendOptions.length > 0 && (
        <Card>
          <Text style={styles.label}>{t('form.withFriends')}</Text>
          <MultiChipGroup options={friendOptions} values={input.participants} onChange={(value) => set('participants', value)}
            labels={Object.fromEntries(friendOptions.map((name) => [name,
              declined.has(name) && !input.participants.includes(name) ? t('form.declinedSuffix', { username: name }) : `@${name}`]))} />
          <AppText variant="small">{t('form.withFriendsHint')}</AppText>
        </Card>
      )}

      <Button title={task ? t('form.saveChanges') : t('form.add')} icon="checkmark" loading={save.isPending} onPress={submit} />
    </View>
  );
}

const styles = StyleSheet.create({
  label: { color: colors.muted, fontSize: 13, fontWeight: '700' },
});
