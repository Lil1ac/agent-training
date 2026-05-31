<template>
  <div class="config-empty-state">
    <el-icon v-if="icon" class="config-empty-state__icon"><component :is="icon" /></el-icon>
    <p class="config-empty-state__title">{{ title }}</p>
    <p v-if="description" class="config-empty-state__desc">{{ description }}</p>
    <div v-if="$slots.default" class="config-empty-state__actions">
      <slot />
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  title: string
  description?: string
  icon?: any
}>()
</script>

<style scoped>
.config-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--config-gap-xs);
  padding: var(--config-gap-xl) var(--config-gap-lg);
  text-align: center;
  background: var(--config-panel-bg);
  border: 1px dashed var(--config-section-border);
  border-radius: var(--config-section-radius);
}

.config-empty-state__icon {
  font-size: 28px;
  color: var(--config-tip-color);
  margin-bottom: var(--config-gap-xs);
}

.config-empty-state__title {
  margin: 0;
  font-size: 14px;
  font-weight: 500;
  color: var(--config-title-color);
}

.config-empty-state__desc {
  margin: 0;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.45;
}

.config-empty-state__actions {
  margin-top: var(--config-gap-sm);
}
</style>

