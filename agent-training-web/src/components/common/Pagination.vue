<template>
  <div class="pagination">
    <el-pagination
      background
      size="small"
      :total="total"
      :page-size="pageSize"
      :page-sizes="pageSizes"
      :current-page="currentPage"
      :layout="layout"
      :pager-count="5"
      @update:current-page="handleCurrentPageUpdate"
      @update:page-size="handlePageSizeUpdate"
    />
  </div>
</template>

<script setup lang="ts">
const props = withDefaults(defineProps<{
  total: number
  currentPage: number
  pageSize: number
  pageSizes?: number[]
  layout?: string
}>(), {
  pageSizes: () => [5, 10, 20, 50],
  layout: 'total, sizes, prev, pager, next, jumper'
})

const emit = defineEmits<{
  (e: 'update:currentPage', v: number): void
  (e: 'update:pageSize', v: number): void
}>()

const handleCurrentPageUpdate = (p: number) => emit('update:currentPage', p)
const handlePageSizeUpdate = (s: number) => emit('update:pageSize', s)

void props
</script>

<style scoped>
.pagination {
  display: flex;
  justify-content: flex-end;
  min-width: 0;
}

.pagination :deep(.el-pagination) {
  flex-wrap: wrap;
  row-gap: 8px;
}
@media (max-width: 600px) {
  .pagination :deep(.el-pagination) { justify-content: center; }
  .pagination :deep(.el-pagination.is-background :is(.btn-prev, .btn-next, li)) {
    min-width: 30px;
    height: 32px;
    margin-inline: 2px;
  }
}
</style>
