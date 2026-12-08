import { Platform, Share } from 'react-native';

/** Pagina aplicației, pusă în mesajele distribuite. */
export const APP_URL = 'https://whatever-app-unitbv.me';

/**
 * Deschide meniul de distribuire al sistemului. Unde nu există (unele browsere pe desktop), copiază textul.
 * Întoarce 'copied' când textul a ajuns în clipboard, ca ecranul să o spună.
 */
export async function shareText(message: string): Promise<'shared' | 'copied' | 'dismissed'> {
  if (Platform.OS === 'web') {
    const web = globalThis.navigator as Navigator | undefined;
    if (web?.share) {
      try {
        await web.share({ text: message });
        return 'shared';
      } catch {
        return 'dismissed';
      }
    }
    await web?.clipboard?.writeText(message);
    return 'copied';
  }
  const result = await Share.share({ message });
  return result.action === Share.dismissedAction ? 'dismissed' : 'shared';
}

/** Salvează un JSON: pe web se descarcă fișierul; pe telefon textul pleacă prin meniul de distribuire. */
export async function shareJson(filename: string, data: unknown): Promise<void> {
  const text = JSON.stringify(data, null, 2);
  if (Platform.OS === 'web') {
    const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    return;
  }
  // shortcut: pe telefon datele pleacă ca text (fără fișier .json); dacă un cont ajunge prea mare, expo-file-system + expo-sharing.
  await Share.share({ message: text, title: filename });
}
