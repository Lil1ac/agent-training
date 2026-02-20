<template>
  <div class="task-editor">
    <div v-if="step === 0" class="task-editor__section">
      <slot name="step1" />
    </div>
    <div v-else-if="step === 1" class="task-editor__section">
      <slot name="step2" />
    </div>
    <div v-else-if="step === 2" class="task-editor__section">
      <slot name="step3" />
    </div>
    <div v-else class="task-editor__section">
      <slot name="step4" />
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  step: number
}>()
</script>

<style scoped>
.task-editor {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  padding: 0;
}

.task-editor__section {
  flex: 1;
  min-height: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
}
</style>
