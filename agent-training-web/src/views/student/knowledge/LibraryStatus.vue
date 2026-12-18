<template>
  <span class="library-status" :class="[statusTone(status), { partial: status === 'PARTIAL' }]">
    {{ statusLabel(status) }}
  </span>
</template>

<script setup lang="ts">
import { statusLabel, statusTone } from './knowledgeState'
defineProps<{ status?: string }>()
</script>

<style scoped>
.library-status {
  display: inline-flex; align-items: center; gap: 7px; white-space: nowrap;
  font-size: 13px; font-weight: 500; line-height: 22px; color: var(--student-muted);
}
.library-status::before { content: ''; width: 7px; height: 7px; border-radius: 50%; background: currentColor; }
.success { color: var(--status-success-color); }
.primary { color: var(--status-running-color); }
.danger { color: var(--status-fail-color); }
.partial { color: var(--student-warning); }
</style>
