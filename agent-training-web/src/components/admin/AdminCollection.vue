<template>
  <section class="admin-collection" :aria-label="title">
    <header class="collection-heading">
      <div class="collection-heading__copy">
        <div class="collection-title">
          <h2>{{ title }}</h2>
          <span class="collection-count" aria-live="polite">{{ total.toLocaleString() }} {{ unit }}</span>
        </div>
        <p v-if="description">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="collection-actions"><slot name="actions" /></div>
    </header>
    <form v-if="$slots.filters" class="collection-filters" aria-label="筛选条件" @submit.prevent="$emit('search')">
      <slot name="filters" />
    </form>
    <div v-loading="loading" :aria-busy="loading" class="collection-results"><slot /></div>
    <footer v-if="$slots.pagination && total > 0" class="collection-pagination"><slot name="pagination" /></footer>
  </section>
</template>

<script setup lang="ts">
withDefaults(defineProps<{
  title: string
  total: number
  unit?: string
  description?: string
  loading?: boolean
}>(), { unit: '条' })

defineEmits<{ search: [] }>()
</script>

<style scoped>
.admin-collection {
  container: admin-collection / inline-size;
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  box-shadow: var(--portal-shadow);
  background: var(--student-surface);
  color: var(--student-text);
}
.collection-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px;
  padding: 18px 20px 14px;
}
.collection-title,
.collection-actions,
.collection-filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.collection-title { gap: 12px; }
.collection-title h2 {
  margin: 0;
  font-size: 17px;
  line-height: 1.4;
  font-weight: 650;
}
.collection-count {
  color: var(--student-muted);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.collection-heading p {
  margin: 4px 0 0;
  color: var(--student-muted);
  font-size: 13px;
  line-height: 1.6;
}
.collection-actions :deep(.el-button + .el-button),
.collection-filters :deep(.el-button + .el-button) { margin-left: 0; }
.collection-filters {
  padding: 0 20px 18px;
  gap: 10px;
}
.collection-filters :deep(.el-input),
.collection-filters :deep(.el-select),
.collection-filters :deep(.el-date-editor.el-input) { width: 145px; }
.collection-filters :deep(.collection-keyword) { width: min(100%, 240px); }
.collection-results {
  min-width: 0;
  min-height: 88px;
}
.collection-results :deep(.el-table) {
  width: 100%;
  --el-table-bg-color: var(--student-surface);
  --el-table-tr-bg-color: var(--student-surface);
  --el-table-border-color: var(--student-border);
  --el-table-header-bg-color: var(--student-shell-bg);
  --el-table-header-text-color: var(--portal-secondary);
  --el-table-row-hover-bg-color: var(--student-hover);
  --el-table-text-color: var(--student-text);
}
.collection-results :deep(.el-table th.el-table__cell) {
  font-size: 13px;
  font-weight: 600;
}
.collection-results :deep(.el-table td.el-table__cell) { padding-block: 10px; font-variant-numeric: tabular-nums; }
.collection-results :deep(.el-table__empty-block) { min-height: 168px; }
.collection-results :deep(.el-button.is-link) { min-height: 30px; font-size: 13px; }
.collection-results :deep(.el-table .cell) { line-height: 1.5; }
.collection-pagination {
  padding: 14px 20px;
  display: flex;
  justify-content: flex-end;
}
.collection-pagination :deep(.el-pagination) {
  max-width: 100%;
  flex-wrap: wrap;
  row-gap: 8px;
}
@container admin-collection (max-width: 600px) {
  .collection-heading { padding: 16px; }
  .collection-title h2 { font-size: 17px; }
  .collection-filters { padding: 0 16px 14px; }
  .collection-filters :deep(.el-input),
  .collection-filters :deep(.el-select),
  .collection-filters :deep(.el-date-editor.el-input) {
    flex: 1 1 125px;
    min-width: 0;
    width: auto;
  }
  .collection-filters :deep(.collection-keyword:not(:only-of-type)) { flex-basis: 100%; }
  .collection-pagination { padding: 12px; justify-content: flex-start; }
}
</style>
