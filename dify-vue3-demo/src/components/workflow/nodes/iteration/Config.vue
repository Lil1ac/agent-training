<template>
  <div class="iteration-config">
    <p class="form-tip">迭代节点对数组元素逐项处理。详细配置以 Dify 为准。</p>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes?: any[]
}>()
</script>

<style scoped>
.iteration-config {
  margin-top: 10px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0;
}
</style>
