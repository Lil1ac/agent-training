<template>
  <span class="library-cover" :class="design" aria-hidden="true">
    <svg viewBox="0 0 80 100" fill="none" focusable="false">
      <rect width="80" height="100" fill="currentColor" />
      <path d="M0 100V0H80L49 57Z" fill="var(--brand-on-solid)" opacity=".06" />
      <g fill="var(--brand-on-solid)">
        <path d="M18 15H46M18 20H34" stroke="var(--brand-on-solid)" stroke-width="2.4" stroke-linecap="round" opacity=".82" />
        <g v-if="design === 'peak'">
          <circle cx="58" cy="43" r="11" fill="var(--book-gold)" />
          <path d="M8 76L35 42L56 66L80 38V100H8Z" opacity=".32" />
          <path d="M8 69L33 55L47 72L70 53L80 59V100H8Z" opacity=".42" />
          <path d="M8 91L26 72L45 81L80 58V100H8Z" fill="var(--book-ink)" opacity=".38" />
          <path d="M8 91L26 72L45 81L80 58" fill="none" stroke="var(--brand-on-solid)" opacity=".85" />
        </g>
        <g v-else-if="design === 'orbit'">
          <circle cx="45" cy="63" r="19" opacity=".24" />
          <circle cx="45" cy="63" r="10" fill="var(--book-gold)" />
          <g fill="none" stroke="var(--brand-on-solid)" stroke-width="1.4" opacity=".9">
            <ellipse v-for="angle in [30, 90, 150]" :key="angle" cx="45" cy="63" rx="32" ry="12"
              :transform="'rotate(' + angle + ' 45 63)'" />
          </g>
          <circle cx="23" cy="46" r="3.5" />
        </g>
        <g v-else-if="design === 'arch'">
          <path d="M16 100V63A28 28 0 0 1 72 63V100Z" opacity=".24" />
          <path d="M24 100V63A20 20 0 0 1 64 63V100Z" opacity=".35" />
          <path d="M32 100V63A12 12 0 0 1 56 63V100Z" fill="var(--book-ink)" opacity=".68" />
          <path d="M8 100V91H22V85H36V79H50V73H64V67H80V100Z" opacity=".75" />
          <circle cx="44" cy="63" r="6" fill="var(--book-gold)" />
        </g>
        <g v-else-if="design === 'wave'">
          <circle cx="30" cy="52" r="14" fill="var(--book-gold)" />
          <path d="M8 59Q28 75 47 60T80 46V100H8Z" fill="var(--book-ink)" opacity=".3" />
          <path v-for="line in 7" :key="line" d="M8 52Q28 68 47 53T80 39" :transform="'translate(0 ' + line * 5 + ')'"
            fill="none" stroke="var(--brand-on-solid)" stroke-width="1.4" opacity=".72" />
        </g>
        <g v-else>
          <path d="M44 49Q33 40 19 41V70Q33 69 44 78Q55 69 69 70V41Q55 40 44 49Z" opacity=".96" />
          <path d="M44 49V77M15 47V75Q30 74 41 81M73 47V75Q58 74 47 81" stroke="var(--book-gold)" stroke-width="2" fill="none" />
          <path d="M44 49V77Q55 70 69 70V41Q55 40 44 49" fill="currentColor" opacity=".22" />
          <path d="M46 26Q47 34 55 35Q47 36 46 44Q45 36 37 35Q45 34 46 26" fill="var(--book-gold)" />
        </g>
      </g>
      <path d="M60 0H69V25L64.5 21L60 25Z" fill="var(--book-gold)" />
      <path d="M0 0H8V100H0Z" fill="var(--book-ink)" opacity=".21" />
      <path d="M3 0V100M9 0V100" stroke="var(--brand-on-solid)" stroke-width="1.5" opacity=".26" />
    </svg>
  </span>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { DatasetItem } from '@/api/knowledgeApi'

const designs = ['peak', 'orbit', 'arch', 'wave'] as const
const props = defineProps<{ dataset?: DatasetItem; pattern?: typeof designs[number] | 'shared' }>()
const design = computed(() => {
  if (!props.dataset) return props.pattern ?? 'peak'
  if (props.dataset.visibility === 'TEACHER_SHARED') return 'shared'
  // 使用稳定编号，切换视图、筛选和再次打开时封面保持一致。
  let hash = 2166136261
  for (const char of props.dataset.id) hash = Math.imul(hash ^ char.charCodeAt(0), 16777619)
  return designs[(hash >>> 4) % designs.length]
})
</script>

<style scoped>
.library-cover {
  display: block; position: relative; flex: none; width: 76px; aspect-ratio: 80 / 106;
  color: var(--book-indigo); border-radius: 10% 6% 6% 10% / 8% 5% 5% 8%;
  background: color-mix(in srgb, currentColor 68%, var(--book-ink)); box-shadow: var(--book-shadow);
}
.library-cover::before {
  position: absolute; content: ''; inset: 88% 2.5% 2% 4%; border-radius: 0 0 3% 6% / 0 0 26% 52%;
  background: linear-gradient(var(--art-edge), var(--art-tile));
}
svg { position: relative; display: block; width: 100%; border-radius: inherit; }
.orbit { color: var(--book-lake); }
.arch { color: var(--book-orchid); }
.wave { color: var(--book-clay); }
.shared { color: var(--book-jade); }
</style>
