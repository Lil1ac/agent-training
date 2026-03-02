<template>
  <div class="loop-start-node">
    <div class="loop-start-circle">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="white" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <polyline points="9 18 15 12 9 6" />
      </svg>
    </div>
    <Handle id="source" type="source" :position="Position.Right" class="loop-start-source" />
  </div>
</template>

<script setup lang="ts">
import { Handle, Position } from '@vue-flow/core'

defineProps<{
  id: string
  data: any
}>()
</script>

<style scoped>
.loop-start-node {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}

.loop-start-circle {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: linear-gradient(135deg, #2970FF 0%, #1C64F2 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 6px rgba(41, 112, 255, 0.3);
}

.loop-start-source {
  width: 8px;
  height: 8px;
  background: #3b82f6;
  border: 2px solid white;
  right: -4px;
  z-index: 10;
  opacity: 0;
  transition: opacity 0.2s;
}

.loop-start-node:hover .loop-start-source {
  opacity: 1;
}
</style>
