<template>
  <div class="task-header">
    <div class="task-header__left">
      <span class="task-header__dot" :class="{ published: task?.publishStatus === 'PUBLISHED' }" />
      <span class="task-header__title">{{ appName }}</span>
      <el-tag v-if="task" size="small" :type="statusTagType" effect="plain">{{ statusText }}</el-tag>
      <el-tag v-if="isDirty" size="small" type="warning">未保存</el-tag>
      <span class="task-header__meta">{{ task?.difyAppId ? `App ${appIdText} · ` : '' }}{{ publishedAtText }}</span>
    </div>

    <div class="task-header__right">
      <el-tooltip :content="'将当前草稿发布为学生可见版本'" placement="bottom">
        <el-button size="small" :type="publishButtonType" :loading="publishLoading" :disabled="!task" @click="$emit('publish')">
          {{ publishButtonText }}
        </el-button>
      </el-tooltip>
      <el-button v-if="task?.publishStatus === 'PUBLISHED'" size="small" type="danger" plain
        :disabled="publishLoading" @click="$emit('unpublish')">取消发布</el-button>
      <el-tooltip content="保存草稿；学生使用的内容在发布后更新" placement="bottom">
        <el-button size="small" :loading="saveLoading" :disabled="!task" @click="$emit('save')">保存草稿</el-button>
      </el-tooltip>
      <el-tooltip v-if="task?.difyAppId" content="从 Dify 同步最新配置" placement="bottom">
        <el-button size="small" type="info" plain :loading="refreshLoading" :disabled="!task" @click="$emit('pull-latest')">拉取</el-button>
      </el-tooltip>
      <el-tooltip content="放弃修改，恢复上次保存" placement="bottom">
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
  (e: 'unpublish'): void
  (e: 'pull-latest'): void
  (e: 'reset'): void
}>()

const appName = computed(() => props.task?.difyAppName || props.task?.name || props.selectedApp?.name || '未选择任务')

const appIdText = computed(() => props.task?.difyAppId || props.selectedApp?.id || '-')

const statusText = computed(() => props.task ? (props.task.publishStatus === 'PUBLISHED' ? '已发布' : '草稿') : '-')

const statusTagType = computed(() => props.task?.publishStatus === 'PUBLISHED' ? 'success' : 'info')

const publishButtonText = computed(() => props.task?.publishStatus === 'PUBLISHED' ? '发布更新' : '发布任务')

const publishButtonType = 'primary'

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
  padding: 5px 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  border-left: 3px solid var(--el-color-primary);
  flex-shrink: 0;
}

.task-header__left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.task-header__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--card-border);
  flex-shrink: 0;
}

.task-header__dot.published {
  background: var(--el-color-success);
  box-shadow: 0 0 5px rgba(0, 181, 120, 0.35);
}

.task-header__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 200px;
}

.task-header__meta {
  font-size: 11px;
  color: var(--text-color-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 200px;
}

.task-header__right {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
</style>
