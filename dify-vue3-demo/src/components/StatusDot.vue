<template>
  <span
    class="status-dot"
    :class="dotClass"
    :title="title"
    role="img"
    :aria-label="title"
  />
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    status?: string | null
    title?: string
  }>(),
  { title: '' }
)

const dotClass = computed(() => {
  const s = (props.status || '').toLowerCase()
  if (s === 'succeeded' || s === 'success' || s === 'completed') return 'status-dot--success'
  if (s === 'failed' || s === 'stopped' || s === 'error') return 'status-dot--failed'
  if (s === 'running' || s === 'processing') return 'status-dot--running'
  return 'status-dot--default'
})

const title = computed(() => {
  if (props.title) return props.title
  const s = (props.status || '').toLowerCase()
  if (s === 'succeeded' || s === 'success') return '成功'
  if (s === 'failed' || s === 'stopped') return '失败'
  if (s === 'running') return '运行中'
  return props.status || '—'
})
</script>

<style scoped>
.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
  display: inline-block;
}

.status-dot--success {
  background: #4ade80;
  box-shadow: 0 0 8px rgba(74, 222, 128, 0.6);
  animation: status-dot-breathe 2s ease-in-out infinite;
}

.status-dot--failed {
  background: #f87171;
  box-shadow: 0 0 8px rgba(248, 113, 113, 0.5);
  animation: status-dot-breathe 2s ease-in-out infinite;
}

.status-dot--running {
  background: #60a5fa;
  box-shadow: 0 0 8px rgba(96, 165, 250, 0.6);
  animation: status-dot-blink 1s ease-in-out infinite;
}

.status-dot--default {
  background: #94a3b8;
  box-shadow: 0 0 6px rgba(148, 163, 184, 0.4);
}

@keyframes status-dot-breathe {
  0%, 100% { opacity: 1; filter: brightness(1); }
  50% { opacity: 0.8; filter: brightness(0.9); }
}

@keyframes status-dot-blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.5; }
}
</style>
