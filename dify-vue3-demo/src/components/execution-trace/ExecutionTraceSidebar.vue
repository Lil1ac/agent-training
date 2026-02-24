<template>
  <div class="trace-sidebar">
    <div class="sidebar-title">筛选</div>
    <el-input
      v-model="localKeyword"
      placeholder="Run ID 或输入内容"
      clearable
      size="small"
      class="sidebar-search"
      @clear="emitChange"
      @keyup.enter="emitChange"
    >
      <template #prefix>
        <el-icon><Search /></el-icon>
      </template>
    </el-input>
    <el-select
      v-model="localTaskId"
      placeholder="按任务"
      clearable
      size="small"
      class="sidebar-select full-width"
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
      placeholder="按状态"
      clearable
      size="small"
      class="sidebar-select full-width"
      @change="emitChange"
    >
      <el-option label="成功" value="SUCCEEDED" />
      <el-option label="失败" value="FAILED" />
      <el-option label="运行中" value="RUNNING" />
    </el-select>
    <el-select
      v-model="localFeedback"
      placeholder="按评价"
      clearable
      size="small"
      class="sidebar-select full-width"
      @change="emitChange"
    >
      <el-option label="全部" value="" />
      <el-option label="满意" value="satisfied" />
      <el-option label="不满意" value="unsatisfied" />
    </el-select>
    <el-button type="primary" size="small" class="full-width" @click="emitChange">应用筛选</el-button>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { Search } from '@element-plus/icons-vue'
import type { Task } from '@/api/types'

const props = defineProps<{
  taskList: Task[]
  keyword: string
  taskId: string
  status: string
  feedback: string
}>()

const emit = defineEmits<{
  (e: 'update:keyword', v: string): void
  (e: 'update:taskId', v: string): void
  (e: 'update:status', v: string): void
  (e: 'update:feedback', v: string): void
  (e: 'filter'): void
}>()

const localKeyword = ref(props.keyword)
const localTaskId = ref(props.taskId)
const localStatus = ref(props.status)
const localFeedback = ref(props.feedback)

watch(
  () => [props.keyword, props.taskId, props.status, props.feedback],
  ([k, t, s, f]) => {
    localKeyword.value = k as string
    localTaskId.value = t as string
    localStatus.value = s as string
    localFeedback.value = f as string
  }
)

function emitChange() {
  emit('update:keyword', localKeyword.value)
  emit('update:taskId', localTaskId.value)
  emit('update:status', localStatus.value)
  emit('update:feedback', localFeedback.value)
  emit('filter')
}
</script>

<style scoped>
.trace-sidebar {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px;
  background: rgba(255, 255, 255, 0.7);
  border-radius: 8px;
  border: 1px solid rgba(0, 0, 0, 0.06);
}

.sidebar-title {
  font-size: 13px;
  font-weight: 600;
  color: #475569;
  margin-bottom: 4px;
}

.sidebar-search,
.sidebar-select.full-width,
.full-width {
  width: 100%;
}
</style>
