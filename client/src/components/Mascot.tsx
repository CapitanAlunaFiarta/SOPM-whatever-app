import { Fit, RiveView, useRiveFile } from '@rive-app/react-native';
import { useIsFocused } from 'expo-router';
import { View } from 'react-native';

import mascotFile from '@/assets/mascot.riv';
import { useI18n } from '@/i18n';

const RATIO = 924 / 780; // artboard-ul „Mascot” din fișier

/**
 * Mascota (animație Rive). Totul e în fișier: clipește, urmărește degetul cu privirea,
 * face cu mâna când e atinsă. Pe web e Mascot.web.tsx.
 */
export function Mascot({ width }: { width: number }) {
  const { t } = useI18n();
  const { riveFile } = useRiveFile(mascotFile);
  // Nu mai desenează cât timp e deschis alt tab sau alt ecran peste Acasă.
  const focused = useIsFocused();
  return (
    <View style={{ width, height: width / RATIO }} accessible accessibilityRole="image" accessibilityLabel={t('home.mascot')}>
      {riveFile ? <RiveView file={riveFile} fit={Fit.Contain} paused={!focused} style={{ flex: 1 }} /> : null}
    </View>
  );
}
