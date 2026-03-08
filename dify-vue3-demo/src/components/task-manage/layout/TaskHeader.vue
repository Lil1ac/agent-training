<template>
  <div class="task-header">
    <div class="task-header__info">
      <div class="task-header__row">
        <span class="task-header__title">{{ appName }}</span>
        <el-tag v-if="task" size="small" :type="statusTagType" class="task-header__tag">{{ statusText }}</el-tag>
        <el-tag v-if="isDirty" size="small" type="warning" class="task-header__tag">未保存</el-tag>
        <span class="task-header__meta">App {{ appIdText }} · {{ publishedAtText }}</span>
      </div>
      <el-tooltip v-if="task" placement="bottom">
        <template #content>
          {{ task.publishStatus === 'PUBLISHED' ? '已发布版本对学生端可见' : '保存草稿后点击「发布任务」可对学生端开放' }}
        </template>
        <span class="task-header__hint">i</span>
      </el-tooltip>
    </div>

    <div class="task-header__actions">
      <el-tooltip :content="task?.publishStatus === 'PUBLISHED' ? '取消后学生端将无法使用已发布版本' : '发布后学生端可使用当前任务'" placement="bottom">
        <el-button size="small" :type="publishButtonType" :loading="publishLoading" :disabled="!task" @click="$emit('publish')">
          {{ publishButtonText }}
        </el-button>
      </el-tooltip>
      <el-tooltip content="保存任务配置与模板，不对外发布" placement="bottom">
        <el-button size="small" :loading="saveLoading" :disabled="!task" @click="$emit('save')">保存草稿</el-button>
      </el-tooltip>
      <el-tooltip content="从 Dify 控制台同步最新工作流配置到本任务" placement="bottom">
        <el-button size="small" type="info" plain :loading="refreshLoading" :disabled="!task" @click="$emit('pull-latest')">
          拉取最新
        </el-button>
      </el-tooltip>
      <el-tooltip content="放弃未保存修改，恢复为上次保存或拉取的状态" placement="bottom">
        <el-button size="small" text :disabled="!task" @click="$emit('reset')">恢复</el-button>
      </el-tooltip>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { DifyApp, Task } from '@/api/types'

const props = defineProps<{
  task: Task | null
  selectedApp: DifyApp | null
  isDirty: boolean
  saveLoading: boolean
  publishLoading: boolean
  refreshLoading: boolean
}>()

defineEmits<{
  (e: 'save'): void
  (e: 'publish'): void
  (e: 'pull-latest'): void
  (e: 'reset'): void
}>()

const appName = computed(() => {
  return props.task?.difyAppName || props.selectedApp?.name || '未选择应用'
})

const appIdText = computed(() => {
  return props.task?.difyAppId || props.selectedApp?.id || '-'
})

const statusText = computed(() => {
  if (!props.task) return '-'
  return props.task.publishStatus === 'PUBLISHED' ? '已发布' : '草稿'
})

const statusTagType = computed(() => {
  if (!props.task) return 'info'
  return props.task.publishStatus === 'PUBLISHED' ? 'success' : 'info'
})

const publishButtonText = computed(() => {
  if (props.task?.publishStatus === 'PUBLISHED') return '取消发布'
  return '发布任务'
})

const publishButtonType = computed(() => {
  if (props.task?.publishStatus === 'PUBLISHED') return 'danger'
  return 'primary'
})

const publishedAtText = computed(() => {
  const raw = props.task?.publishedAt
  if (!raw) return '-'
  const d = new Date(raw)
  if (Number.isNaN(d.getTime())) return String(raw)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
})
</script>

<style scoped>
.task-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 12px;
  background: var(--card-bg, #fff);
  border: 1px solid var(--card-border, #e2e8f0);
  border-radius: 8px;
  border-left: 3px solid var(--el-color-primary, #00b578);
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.task-header:hover {
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

.task-header__info {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}

.task-header__row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex-wrap: wrap;
}

.task-header__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color, #0f172a);
  line-height: 1.3;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 220px;
}

.task-header__tag {
  flex-shrink: 0;
}

.task-header__meta {
  font-size: 11px;
  color: var(--text-color-secondary, #64748b);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 200px;
}

.task-header__hint {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  font-size: 11px;
  font-weight: 600;
  color: var(--el-color-primary);
  background: var(--primary-light);
  border-radius: 50%;
  cursor: help;
  flex-shrink: 0;
}

.task-header__actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
  flex-shrink: 0;
}
</style>
