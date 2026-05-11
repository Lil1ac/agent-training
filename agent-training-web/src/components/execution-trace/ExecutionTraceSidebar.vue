<template>
  <div class="trace-sidebar" :class="{ 'trace-sidebar--inline': inline }">
    <div v-if="!inline" class="sidebar-title">筛选</div>
    <div class="sidebar-fields" :class="{ 'sidebar-fields--row': inline }">
      <el-input
        v-model="localKeyword"
        :placeholder="inline ? '任务名 / 关键词' : '任务名或输入内容'"
        clearable
        size="small"
        class="sidebar-search"
        :class="{ 'sidebar-search--inline': inline }"
        @clear="emitChange"
        @keyup.enter="emitChange"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
      <el-select
        v-model="localTaskId"
        placeholder="任务"
        clearable
        size="small"
        class="sidebar-select"
        :class="{ 'full-width': !inline }"
        @change="emitChange"
      >
        <el-option label="全部任务" value="" />
        <el-option
          v-for="t in taskList"
          :key="t.id"
          :label="t.name"
          :value="t.id"
        />
      </el-select>
      <el-select
        v-model="localStatus"
        placeholder="状态"
        clearable
        size="small"
        class="sidebar-select"
        :class="{ 'full-width': !inline }"
        @change="emitChange"
      >
        <el-option label="成功" value="SUCCEEDED" />
        <el-option label="失败" value="FAILED" />
        <el-option label="运行中" value="RUNNING" />
      </el-select>
      <el-select
        v-model="localFeedback"
        placeholder="评价"
        clearable
        size="small"
        class="sidebar-select"
        :class="{ 'full-width': !inline }"
        @change="emitChange"
      >
        <el-option label="全部" value="" />
        <el-option label="满意" value="satisfied" />
        <el-option label="不满意" value="unsatisfied" />
      </el-select>
      <el-select
        v-model="localExecutionMode"
        placeholder="执行模式"
        clearable
        size="small"
        class="sidebar-select"
        :class="{ 'full-width': !inline }"
        @change="emitChange"
      >
        <el-option label="全部" value="" />
        <el-option label="标准演练" value="STANDARD" />
        <el-option label="自由实验" value="EXPERIMENT" />
      </el-select>
      <el-button type="primary" size="small" :class="{ 'full-width': !inline }" @click="emitChange">
        {{ inline ? '筛选' : '应用筛选' }}
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { Search } from '@element-plus/icons-vue'
import type { Task } from '@/api/types'

const props = withDefaults(
  defineProps<{
    taskList: Task[]
    keyword: string
    taskId: string
    status: string
    feedback: string
    executionMode?: string
    /** 内联模式：用于顶部工具栏横向排列 */
    inline?: boolean
  }>(),
  { inline: false, executionMode: '' }
)

const emit = defineEmits<{
  (e: 'update:keyword', v: string): void
  (e: 'update:taskId', v: string): void
  (e: 'update:status', v: string): void
  (e: 'update:feedback', v: string): void
  (e: 'update:executionMode', v: string): void
  (e: 'filter'): void
}>()

const localKeyword = ref(props.keyword)
const localTaskId = ref(props.taskId)
const localStatus = ref(props.status)
const localFeedback = ref(props.feedback)
const localExecutionMode = ref(props.executionMode ?? '')

watch(
  () => [props.keyword, props.taskId, props.status, props.feedback, props.executionMode],
  ([k, t, s, f, m]) => {
    localKeyword.value = k as string
    localTaskId.value = t as string
    localStatus.value = s as string
    localFeedback.value = f as string
    localExecutionMode.value = (m as string) ?? ''
  }
)

function emitChange() {
  emit('update:keyword', localKeyword.value)
  emit('update:taskId', localTaskId.value)
  emit('update:status', localStatus.value)
  emit('update:feedback', localFeedback.value)
  emit('update:executionMode', localExecutionMode.value)
  emit('filter')
}
</script>

<style scoped>
.trace-sidebar {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px;
  background: var(--card-bg);
  border-radius: 8px;
  border: 1px solid var(--card-border);
}

.trace-sidebar--inline {
  padding: 0;
  background: transparent;
  border: none;
  gap: 0;
}

.sidebar-fields--row {
  display: grid;
  grid-template-columns: minmax(160px, 1.35fr) minmax(112px, 0.95fr) minmax(88px, 0.7fr) minmax(88px, 0.7fr) minmax(108px, 0.8fr) auto;
  align-items: center;
  gap: 6px;
}

.sidebar-fields--row .sidebar-search--inline {
  width: 100%;
}

.sidebar-fields--row .sidebar-select {
  width: 100%;
}

.sidebar-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--panel-text);
  margin-bottom: 4px;
}

.sidebar-search,
.sidebar-select.full-width,
.full-width {
  width: 100%;
}

@media (max-width: 1100px) {
  .sidebar-fields--row {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .sidebar-fields--row {
    grid-template-columns: 1fr;
  }
}
</style>
