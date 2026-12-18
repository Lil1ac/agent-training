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

import { getStatusTagType, traceStatusLabel } from '@/utils/executionTraceFormat'

const props = defineProps<{ status?: string | null; title?: string }>()
const dotClass = computed(() => 'status-dot--' + getStatusTagType(props.status || ''))
const title = computed(() => props.title || traceStatusLabel(props.status || ''))
</script>

<style scoped>
.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
  display: inline-block;
}

.status-dot--success { background: var(--status-success-color); }
.status-dot--danger { background: var(--status-fail-color); }
.status-dot--primary { background: var(--status-running-color); }
.status-dot--info { background: var(--status-default-color); }
</style>
