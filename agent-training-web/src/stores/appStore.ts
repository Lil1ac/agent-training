import { ref, watch } from 'vue'
import { defineStore } from 'pinia'
import type { RouteLocationRaw } from 'vue-router'

// ---------- helpers ----------

function load<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key)
    return raw != null ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}

function save(key: string, value: unknown) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch { /* quota exceeded — ignore */ }
}

// ---------- types ----------

export interface RecentVisit {
  title: string
  route: RouteLocationRaw
  icon?: string
}

// ---------- theme / density ----------

type Theme = 'system' | 'light' | 'dark'
type Density = 'comfortable' | 'compact'

function applyTheme(theme: Theme) {
  const root = document.documentElement
  const isDark = theme === 'dark' || (theme === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  root.setAttribute('data-theme', isDark ? 'dark' : 'light')
  root.classList.toggle('dark', isDark)
}

function applyDensity(density: Density) {
  document.documentElement.setAttribute('data-density', density)
}

export function relativeTime(iso: string | null): string {
  if (!iso) return ''
  const diff = Date.now() - new Date(iso).getTime()
  const mins = Math.floor(diff / 60000)
  if (mins < 1) return '刚刚'
  if (mins < 60) return `${mins}分钟前`
  const hours = Math.floor(mins / 60)
  if (hours < 24) return `${hours}小时前`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}天前`
  return new Date(iso).toLocaleDateString('zh-CN')
}

// ---------- store ----------

export const useAppStore = defineStore('app', () => {
  // --- preferences ---
  const theme = ref<Theme>(load<Theme>('app_theme', 'system'))
  const density = ref<Density>(load<Density>('app_density', 'comfortable'))

  // --- recent visits ---
  const recentVisits = ref<RecentVisit[]>(load<RecentVisit[]>('app_recent_visits', []))

  function recordVisit(entry: RecentVisit) {
    const filtered = recentVisits.value.filter(v => {
      const existing = typeof v.route === 'object' && 'name' in v.route ? v.route.name : null
      const incoming = typeof entry.route === 'object' && 'name' in entry.route ? entry.route.name : null
      return existing !== incoming
    })
    recentVisits.value = [entry, ...filtered].slice(0, 10)
    save('app_recent_visits', recentVisits.value)
  }

  // --- side effects ---
  watch(theme, (t) => { applyTheme(t); save('app_theme', t) }, { immediate: true })
  watch(density, (d) => { applyDensity(d); save('app_density', d) }, { immediate: true })

  if (typeof window !== 'undefined') {
    window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
      if (theme.value === 'system') applyTheme('system')
    })
  }

  return {
    theme,
    density,
    recentVisits,
    recordVisit
  }
})
