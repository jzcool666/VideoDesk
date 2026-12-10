// 管理暖纸浅色（paper）与柔和石墨深色（dark）双主题切换，通过 storage.js 持久化。
import { computed, ref } from 'vue';
import { readStorage, writeStorage } from '../storage.js';

const THEME_KEY = 'theme';
const META_COLORS = {
  paper: '#f6f4ef',
  dark: '#111215',
};

function readInitialTheme() {
  const saved = readStorage(THEME_KEY);
  return saved === 'dark' ? 'dark' : 'paper';
}

function applyThemeToDocument(mode) {
  if (typeof document === 'undefined') return;
  document.documentElement.dataset.theme = mode;
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', META_COLORS[mode] || META_COLORS.paper);
}

/** 协调工作台主题状态与持久存储。 */
export function useTheme() {
  const theme = ref(readInitialTheme());
  applyThemeToDocument(theme.value);

  const isDark = computed(() => theme.value === 'dark');
  const themeLabel = computed(() => (isDark.value ? '切换暖纸浅色' : '切换石墨深色'));

  function setTheme(next) {
    const resolved = next === 'dark' ? 'dark' : 'paper';
    theme.value = resolved;
    applyThemeToDocument(resolved);
    try {
      writeStorage(THEME_KEY, resolved);
    } catch {
      /* 存储受限时保留内存主题 */
    }
  }

  function toggleTheme() {
    setTheme(theme.value === 'dark' ? 'paper' : 'dark');
  }

  return {
    theme,
    isDark,
    themeLabel,
    setTheme,
    toggleTheme,
  };
}
