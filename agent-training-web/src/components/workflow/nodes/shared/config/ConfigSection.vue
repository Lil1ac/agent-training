<template>
  <section class="config-section">
    <header v-if="title || description || $slots.actions" class="config-section__header">
      <div class="config-section__title-wrap">
        <h4 v-if="title" class="config-section__title">{{ title }}</h4>
        <p v-if="description" class="config-section__desc">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="config-section__actions">
        <slot name="actions" />
      </div>
    </header>
    <div class="config-section__body">
      <slot />
    </div>
  </section>
</template>

<script setup lang="ts">
defineProps<{
  title?: string
  description?: string
}>()
</script>

<style scoped>
.config-section {
  background: var(--config-section-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  padding: 12px 14px;
  margin-bottom: var(--config-gap-md);
  min-width: 0;
  max-width: 100%;
}

.config-section__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-md);
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--config-section-border);
}

.config-section__title-wrap {
  min-width: 0;
}

.config-section__title {
  margin: 0 0 var(--config-gap-xs);
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}

.config-section__desc {
  margin: 0;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.5;
}

.config-section__actions {
  flex-shrink: 0;
}

.config-section__body {
  min-width: 0;
}
</style>
