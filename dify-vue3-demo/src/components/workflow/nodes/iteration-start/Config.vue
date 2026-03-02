<template>
  <div class="iteration-start-config">
    <p class="form-tip">迭代开始为迭代内部结构节点，无需额外配置。</p>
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
.iteration-start-config {
  margin-top: 10px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0;
}
</style>
