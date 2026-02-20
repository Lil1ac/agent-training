<template>
  <div class="task-steps">
    <el-steps :active="modelValue" finish-status="success" simple>
      <el-step title="基础信息" />
      <el-step title="模板配置" />
      <el-step title="权限与协议" />
      <el-step title="预览与发布" />
    </el-steps>

    <div class="task-steps__actions">
      <el-button size="small" :disabled="modelValue <= 0" @click="requestChange(modelValue - 1)">上一步</el-button>
      <el-button size="small" type="primary" :disabled="modelValue >= 3" @click="requestChange(modelValue + 1)">下一步</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  modelValue: number
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: number): void
  (e: 'request-change', v: number): void
}>()

const requestChange = (next: number) => {
  emit('request-change', next)
}
</script>

<style scoped>
.task-steps {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 16px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: var(--el-border-radius-base);
  box-shadow: var(--card-shadow);
  transition: box-shadow 0.2s ease;
}

.task-steps:hover {
  box-shadow: 0 2px 16px rgba(0, 0, 0, 0.04);
}

.task-steps__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.task-steps :deep(.el-steps) {
  flex: 1;
  min-width: 0;
}

.task-steps :deep(.el-steps--simple) {
  padding: 4px 0;
}

.task-steps :deep(.el-step.is-simple .el-step__title) {
  font-size: 13px;
  line-height: 1.3;
  color: var(--text-color);
  transition: color 0.2s ease;
}

.task-steps :deep(.el-step.is-process .el-step__title) {
  color: var(--el-color-primary);
  font-weight: 600;
}

.task-steps :deep(.el-step.is-simple .el-step__arrow) {
  margin: 0 8px;
  color: var(--card-border);
}

.task-steps :deep(.el-step__icon.is-text) {
  border-color: var(--el-color-primary);
  background: var(--primary-light);
  color: var(--el-color-primary);
}
</style>
