<template>
  <el-table class="record-table" :cell-style="cellStyle">
    <slot />
  </el-table>
</template>

<script setup lang="ts">
import type { CSSProperties } from 'vue'

// 窄屏直接复用当前列名和单元格，不复制记录，也不重建表格导致勾选丢失。
function cellStyle({ column }: { column: { label?: string; type: string } }): CSSProperties {
  const label = column.type === 'selection' ? '选择' : column.label || ''
  return { '--field-label': JSON.stringify(label) }
}
</script>

<style scoped>
.record-table { container: records / inline-size; }
@container records (max-width: 600px) {
  /* 保留原表格的全选控件和单元格渲染。仅在窄屏取消列的固定宽度。 */
  .record-table :deep(.el-table__body-wrapper .el-scrollbar__view),
  .record-table :deep(.el-table__body),
  .record-table :deep(.el-table__header),
  .record-table :deep(.el-table__empty-block) {
    display: block;
    width: 100% !important;
    min-width: 0;
  }
  .record-table :deep(.el-table__empty-block) { display: grid; place-items: center; }
  .record-table :deep(colgroup),
  .record-table :deep(.el-scrollbar__bar.is-horizontal),
  .record-table :deep(.el-table-fixed-column--right::before) { display: none; }
  .record-table :deep(thead),
  .record-table :deep(thead tr),
  .record-table :deep(tbody) { display: block; }
  .record-table :deep(th:not(.el-table-column--selection)) {
    position: absolute !important;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
  .record-table :deep(th.el-table-column--selection) {
    display: block;
    padding: 3px 16px;
    border-bottom: 0;
  }
  .record-table :deep(th.el-table-column--selection .cell) {
    display: flex;
    align-items: center;
    padding: 0;
    gap: 10px;
  }
  .record-table :deep(th.el-table-column--selection .cell::after) { content: '全选本页'; }
  .record-table :deep(.el-table__row) {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 8px;
    padding: 16px;
    border-top: 1px solid var(--student-border);
  }
  @media (hover: hover) {
    .record-table :deep(.el-table__row:hover) { background: var(--student-hover); }
  }
  .record-table :deep(.el-table__row td.el-table__cell) {
    position: static !important;
    display: grid;
    grid-template-columns: 76px minmax(0, 1fr);
    align-items: center;
    gap: 8px;
    padding: 0;
    border: 0;
    font-size: 13px;
    text-align: left;
    white-space: normal;
    background: transparent !important;
  }
  .record-table :deep(.el-table__row td:not(.el-table-fixed-column--right)::before) {
    content: var(--field-label);
    color: var(--student-muted);
    font-size: 12px;
  }
  .record-table :deep(.el-table__row td .cell) {
    box-sizing: border-box;
    padding: 0;
    width: 100% !important;
    min-width: 0;
    line-height: 1.6;
    white-space: normal;
    word-break: normal;
    overflow-wrap: anywhere;
  }
  .record-table :deep(.el-table__row td.el-table-fixed-column--right .cell) {
    grid-column: 1 / -1;
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    align-items: center;
    gap: 8px 14px;
    padding-top: 8px;
    border-top: 1px solid var(--portal-line);
  }
  .record-table :deep(.el-table-fixed-column--right .el-button + .el-button) { margin: 0; }
  .record-table :deep(.el-table__row td.el-table-column--selection) {
    display: flex;
    flex-direction: row-reverse;
    justify-content: flex-end;
    gap: 10px;
  }
  .record-table :deep(.el-table__row td.el-table-column--selection .cell) { width: auto !important; }
  .record-table :deep(.el-checkbox) { min-height: 32px; }
  .record-table :deep(.el-button.is-link) { min-height: 36px; font-size: 14px; }
}
</style>
