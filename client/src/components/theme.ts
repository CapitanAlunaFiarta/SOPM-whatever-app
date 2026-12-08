import { reloadAppAsync } from 'expo';
import { Appearance, Platform } from 'react-native';

import { getItemSync, setItemSync } from '@/lib/storage';

const DARK = {
  background: '#070b14',
  surface: '#0f172a',
  elevated: '#172033',
  input: '#0a1020',
  border: '#24324a',
  text: '#f8fafc',
  muted: '#94a3b8',
  faint: '#64748b',
  cyan: '#38bdf8',
  indigo: '#6366f1',
  violet: '#8b5cf6',
  green: '#34d399',
  amber: '#fbbf24',
  red: '#fb7185',
};

/** Aceleași roluri pe fundal deschis; textele și accentele au cel puțin 4,5:1 contrast pe carduri. */
const LIGHT: typeof DARK = {
  background: '#f3f5f9',
  surface: '#ffffff',
  elevated: '#edf1f6',
  input: '#ffffff',
  border: '#d2dae5',
  text: '#0f172a',
  muted: '#475569',
  faint: '#5b6b7f',
  cyan: '#0369a1',
  indigo: '#4f46e5',
  violet: '#6d28d9',
  green: '#047857',
  amber: '#9a4a07',
  red: '#be123c',
};

export const THEME_PREFERENCES = ['system', 'dark', 'light'] as const;
export type ThemePreference = (typeof THEME_PREFERENCES)[number];
const THEME_KEY = 'whatever.theme';

/**
 * Tema se alege o singură dată, la pornire: stilurile (StyleSheet.create) se calculează când se încarcă fișierele,
 * așa că o temă nouă cere repornirea aplicației. Implicit rămâne cea întunecată.
 */
function savedPreference(): ThemePreference {
  const saved = getItemSync(THEME_KEY);
  return saved === 'system' || saved === 'light' ? saved : 'dark';
}

export const themePreference = savedPreference();
export const scheme: 'dark' | 'light' = themePreference === 'system'
  ? (Appearance.getColorScheme() === 'light' ? 'light' : 'dark') : themePreference;
export const colors = scheme === 'light' ? LIGHT : DARK;

// Dialogurile native și tastatura urmează tema aleasă (nu pe cea a telefonului).
if (themePreference !== 'system' && Platform.OS !== 'web') Appearance.setColorScheme(themePreference);
if (Platform.OS === 'web' && typeof document !== 'undefined') document.body.style.backgroundColor = colors.background;

/** Salvează tema și repornește aplicația (pe web reîncarcă pagina), ca toate ecranele să o folosească. */
export async function setThemePreference(value: ThemePreference): Promise<void> {
  setItemSync(THEME_KEY, value);
  await reloadAppAsync('theme');
}

export type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger' | 'accent';

export const toneColor: Record<Tone, string> = {
  neutral: colors.muted,
  info: colors.cyan,
  success: colors.green,
  warning: colors.amber,
  danger: colors.red,
  accent: colors.indigo,
};

export const radius = { sm: 8, md: 12, lg: 18 } as const;
export const MAX_CONTENT_WIDTH = 920;
