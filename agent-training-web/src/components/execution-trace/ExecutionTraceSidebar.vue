<template>
  <div class="filter-sidebar" :class="{ 'filter-sidebar--inline': inline }">
    <div v-if="!inline" class="filter-sidebar__title">筛选条件</div>
    <div class="filter-sidebar__fields" :class="{ 'filter-sidebar__fields--row': inline }">
      <div class="filter-sidebar__field filter-sidebar__field--search">
        <el-input
          v-model="localKeyword"
          :placeholder="inline ? '任务名 / 关键词' : '任务名或输入内容'"
          clearable
          size="small"
          @clear="emitChange"
          @keyup.enter="emitChange"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>
      <div class="filter-sidebar__field">
        <el-select
          v-model="localTaskId"
          placeholder="任务"
          clearable
          size="small"
          class="filter-sidebar__select"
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
      </div>
      <div class="filter-sidebar__field">
        <el-select
          v-model="localStatus"
          placeholder="状态"
          clearable
          size="small"
          class="filter-sidebar__select"
          @change="emitChange"
        >
          <el-option label="成功" value="SUCCEEDED" />
          <el-option label="失败" value="FAILED" />
          <el-option label="运行中" value="RUNNING" />
        </el-select>
      </div>
      <div class="filter-sidebar__field">
        <el-select
          v-model="localFeedback"
          placeholder="评价"
          clearable
          size="small"
          class="filter-sidebar__select"
          @change="emitChange"
        >
          <el-option label="全部" value="" />
          <el-option label="满意" value="satisfied" />
          <el-option label="不满意" value="unsatisfied" />
        </el-select>
      </div>
      <div class="filter-sidebar__field">
        <el-select
          v-model="localExecutionMode"
          placeholder="执行模式"
          clearable
          size="small"
          class="filter-sidebar__select"
          @change="emitChange"
        >
          <el-option label="全部" value="" />
          <el-option label="标准演练" value="STANDARD" />
          <el-option label="自由实验" value="EXPERIMENT" />
        </el-select>
      </div>
      <div class="filter-sidebar__field filter-sidebar__field--action">
        <el-button type="primary" size="small" @click="emitChange">
          {{ inline ? '筛选' : '应用筛选' }}
        </el-button>
      </div>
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
.filter-sidebar {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  background: var(--card-bg);
  border-radius: 8px;
  border: 1px solid var(--card-border);
}

.filter-sidebar--inline {
  padding: 0;
  background: transparent;
  border: none;
  gap: 0;
}

.filter-sidebar__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
}

.filter-sidebar__fields--row {
  display: grid;
  grid-template-columns: minmax(150px, 1.4fr) minmax(110px, 0.9fr) minmax(90px, 0.7fr) minmax(90px, 0.7fr) minmax(110px, 0.8fr) auto;
  align-items: start;
  gap: 7px;
}

.filter-sidebar__fields:not(.filter-sidebar__fields--row) {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.filter-sidebar__field {
  min-width: 0;
}

.filter-sidebar__field--action {
  flex-shrink: 0;
}

.filter-sidebar__select {
  width: 100%;
}

@media (max-width: 1100px) {
  .filter-sidebar__fields--row {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .filter-sidebar__fields--row {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
