<template>
  <div class="task-header">
    <div class="task-header__left">
      <h2 class="task-header__title">{{ appName }}</h2>
      <el-tag v-if="task" size="small" :type="statusTagType" effect="plain">{{ statusText }}</el-tag>
      <el-tag v-if="isDirty" size="small" type="warning">未保存</el-tag>
      <span v-if="task?.difyAppId || task?.publishedAt" class="task-header__meta">
        <span v-if="task?.difyAppId">App {{ appIdText }}</span>
        <span v-if="task?.publishedAt">发布于 {{ publishedAtText }}</span>
      </span>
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

const appName = computed(() => props.task?.name || props.task?.difyAppName || props.selectedApp?.name || '未选择任务')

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
.task-header { display: flex; align-items: flex-start; justify-content: space-between; flex-wrap: wrap; gap: 10px 16px; padding: 8px 2px 12px; }
.task-header__left { min-width: 0; flex: 1 1 190px; display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.task-header__title { min-width: 0; margin: 0 4px 0 0; overflow-wrap: anywhere; font-size: clamp(17px, 1.5vw, 21px); line-height: 1.35; color: var(--student-text); }
.task-header__meta { display: flex; flex-wrap: wrap; width: 100%; gap: 2px 12px; color: var(--student-muted); font-size: 12px; overflow-wrap: anywhere; }
.task-header__right { display: flex; align-items: center; flex-wrap: wrap; gap: 4px; }
.task-header__right :deep(.el-button) { min-height: 30px; margin: 0; }
</style>
