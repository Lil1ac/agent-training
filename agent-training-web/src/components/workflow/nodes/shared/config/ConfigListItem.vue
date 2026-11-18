<template>
  <div class="config-list-item">
    <div class="config-list-item__main">
      <slot />
    </div>
    <div v-if="$slots.actions" class="config-list-item__actions">
      <slot name="actions" />
    </div>
  </div>
</template>

<script setup lang="ts">
// 列表项只负责结构和间距，具体表单控件由调用方提供。
</script>

<style scoped>
.config-list-item {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: var(--config-gap-md);
  padding: var(--config-gap-md);
  background: var(--config-panel-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  min-width: 0;
  max-width: 100%;
}

.config-list-item__main {
  flex: 1;
  min-width: 0;
}

.config-list-item__actions {
  flex-shrink: 0;
  margin-left: auto;
}
</style>
