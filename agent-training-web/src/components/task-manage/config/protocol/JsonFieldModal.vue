<!--
  期望值 JSON 编辑小弹窗：在「配置字段」步骤中编辑复杂期望值时使用，支持格式化与应用。
-->
<template>
  <el-dialog :model-value="visible" title="编辑期望值 (JSON)" width="min(720px, 94vw)" class="json-field-modal" @update:model-value="$emit('update:visible', $event)">
    <el-input :model-value="text" type="textarea" :rows="14" placeholder="请输入 JSON" @update:model-value="$emit('update:text', $event)" />
    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button @click="$emit('format')">格式化</el-button>
      <el-button type="primary" @click="$emit('apply')">应用</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
defineProps<{
  visible: boolean
  text: string
}>()

defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'update:text', v: string): void
  (e: 'format'): void
  (e: 'apply'): void
}>()
</script>
