<template>
  <div class="iteration-start-node container-entry" title="迭代开始" style="--entry-ink: var(--node-type-iteration-start)">
    <div class="entry-icon">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <polyline points="9 18 15 12 9 6" />
      </svg>
    </div>
    <Handle id="source" type="source" :position="Position.Right" class="entry-port" />
  </div>
</template>

<script setup lang="ts">
import { Handle, Position } from '@vue-flow/core'

defineProps<{
  id: string
  data: any
}>()
</script>

<style scoped src="../shared/container-entry.css"></style>
