import riveWasm from '@rive-app/canvas/rive.wasm';
import { Fit, Layout, RuntimeLoader, useRive } from '@rive-app/react-canvas';
import { View } from 'react-native';

import mascotFile from '@/assets/mascot.riv';
import { useI18n } from '@/i18n';

const RATIO = 924 / 780; // artboard-ul „Mascot” din fișier
const LAYOUT = new Layout({ fit: Fit.Contain });

// Altfel runtime-ul își descarcă wasm-ul de pe unpkg.com. @rive-app/canvas e dependența fixă a lui react-canvas, deci
// wasm-ul are aceeași versiune ca JS-ul; testul UI al mascotei verifică dacă se desenează.
RuntimeLoader.setWasmUrl(riveWasm);

/** Mascota pe web: același fișier .riv ca pe telefon, desenat într-un <canvas>. */
export function Mascot({ width }: { width: number }) {
  const { t } = useI18n();
  const { RiveComponent } = useRive({
    src: mascotFile,
    stateMachine: 'State Machine 1',
    autoplay: true,
    autoBind: true,
    layout: LAYOUT,
    // Pe telefon pagina se derulează și când degetul pornește de pe mascotă.
    isTouchScrollEnabled: true,
  });
  return (
    <View style={{ width, height: width / RATIO }} role="img" aria-label={t('home.mascot')}>
      <RiveComponent />
    </View>
  );
}
