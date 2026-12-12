<!--
  协议 JSON 导入/导出弹窗：导入时粘贴 JSON 并应用，导出时展示并复制到剪贴板。
-->
<template>
  <el-dialog :model-value="visible" :title="title" width="min(820px, 94vw)" @update:model-value="$emit('update:visible', $event)">
    <el-input :model-value="text" type="textarea" :rows="18" placeholder="粘贴 JSON" @update:model-value="$emit('update:text', $event)" />
    <template #footer>
      <el-button @click="$emit('update:visible', false)">关闭</el-button>
      <el-button v-if="mode === 'import'" type="primary" @click="$emit('applyImport')">应用</el-button>
      <el-button v-else type="primary" @click="$emit('copyExport')">复制</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
defineProps<{
  visible: boolean
  mode: 'import' | 'export'
  title: string
  text: string
}>()

defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'update:text', v: string): void
  (e: 'applyImport'): void
  (e: 'copyExport'): void
}>()
</script>
