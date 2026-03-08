<template>
  <div class="iteration-start-node">
    <div class="iteration-start-circle">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="white" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <polyline points="9 18 15 12 9 6" />
      </svg>
    </div>
    <Handle id="source" type="source" :position="Position.Right" class="iteration-start-source" />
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
.iteration-start-node {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}

.iteration-start-circle {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: linear-gradient(135deg, #0d9488 0%, #0f766e 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 6px rgba(13, 148, 136, 0.3);
}

.iteration-start-source {
  width: 8px;
  height: 8px;
  background: #14b8a6;
  border: 2px solid white;
  right: -4px;
  z-index: 10;
  opacity: 0;
  transition: opacity 0.2s;
}

.iteration-start-node:hover .iteration-start-source {
  opacity: 1;
}
</style>
