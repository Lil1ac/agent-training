<template>
  <section class="admin-collection" :aria-label="title">
    <header class="collection-heading">
      <div class="collection-heading__copy">
        <div class="collection-title">
          <h2>{{ title }}</h2>
          <span class="collection-count">{{ total.toLocaleString() }} {{ unit }}</span>
        </div>
        <p v-if="description">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="collection-actions"><slot name="actions" /></div>
    </header>
    <form v-if="$slots.filters" class="collection-filters" aria-label="筛选条件" @submit.prevent="$emit('search')">
      <slot name="filters" />
    </form>
    <div v-loading="loading" :aria-busy="loading" class="collection-results"><slot /></div>
    <footer v-if="$slots.pagination" class="collection-pagination"><slot name="pagination" /></footer>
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
  border-radius: 14px;
  background: var(--student-surface);
  color: var(--student-text);
}
.collection-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px;
  padding: 22px 24px 18px;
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
  font-size: 19px;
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
  padding: 0 24px 18px;
  gap: 8px;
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
  --el-table-header-text-color: var(--student-muted);
  --el-table-row-hover-bg-color: var(--student-accent-soft);
  --el-table-text-color: var(--student-text);
}
.collection-results :deep(.el-table th.el-table__cell) {
  font-size: 12px;
  font-weight: 600;
}
.collection-results :deep(.el-table td.el-table__cell) { padding-block: 12px; }
.collection-results :deep(.el-table__empty-block) { min-height: 126px; }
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
  .collection-filters :deep(.collection-keyword) { flex-basis: 100%; }
  .collection-pagination { padding: 12px; justify-content: flex-start; }
  /* 小屏让操作列随表格横向滚动，避免固定列遮住账号或记录名称。 */
  .collection-results :deep(.el-table-fixed-column--right) { position: static !important; }
}
</style>
