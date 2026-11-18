<template>
  <div class="config-row" :class="{ 'config-row--compact': compact }">
    <label v-if="label" class="config-row__label">{{ label }}</label>
    <div class="config-row__control">
      <slot />
    </div>
    <p v-if="hint" class="config-row__hint">{{ hint }}</p>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  label?: string
  hint?: string
  compact?: boolean
}>()
</script>

<style scoped>
.config-row {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-xs);
  margin-bottom: var(--config-gap-md);
  min-width: 0;
  max-width: 100%;
}

.config-row:last-child {
  margin-bottom: 0;
}

.config-row--compact {
  margin-bottom: var(--config-gap-sm);
}

.config-row__label {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
  font-weight: 500;
}

.config-row__control {
  min-width: 0;
  width: 100%;
  max-width: 100%;
}

.config-row__hint {
  margin: 0;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.45;
}
</style>
