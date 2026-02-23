<!--
  执行统计页（教师端）：按任务展示执行统计（总次数、成功、失败、停止、平均耗时）。
  路由：/statistics
-->
<template>
  <div class="statistics-container">
    <div class="statistics-header glass-panel">
      <h2 class="page-title">执行统计</h2>
      <p class="page-desc">各任务的执行次数与结果分布，便于掌握实训整体情况。</p>
      <div class="search-row">
        <el-input
          v-model="searchKeyword"
          placeholder="按任务名称搜索..."
          clearable
          class="search-input"
          @input="applyFilter"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>
    </div>

    <div v-loading="loading" class="statistics-content">
      <el-empty v-if="!loading && filteredTasks.length === 0" description="暂无任务或未匹配到任务" :image-size="80" />
      <div v-else class="stats-grid">
        <div
          v-for="task in filteredTasks"
          :key="task.id"
          class="glass-card stats-card"
        >
          <div class="card-header">
            <h3 class="task-name" :title="task.name">{{ task.name }}</h3>
            <el-tag v-if="task.difficulty" size="small" type="info">{{ difficultyLabel(task.difficulty) }}</el-tag>
          </div>
          <div v-if="statsMap.get(task.id)" class="stats-grid-inner">
            <div class="stat-item">
              <span class="stat-label">总次数</span>
              <span class="stat-value">{{ statsMap.get(task.id)!.total }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">成功</span>
              <span class="stat-value success">{{ statsMap.get(task.id)!.succeeded }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">失败</span>
              <span class="stat-value failed">{{ statsMap.get(task.id)!.failed }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">停止</span>
              <span class="stat-value">{{ statsMap.get(task.id)!.stopped }}</span>
            </div>
            <div class="stat-item full-width">
              <span class="stat-label">平均耗时</span>
              <span class="stat-value">{{ formatDuration(statsMap.get(task.id)!.avgDurationMs) }}</span>
            </div>
          </div>
          <div v-else class="stats-placeholder">
            <span class="placeholder-text">暂无数据</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { Search } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task } from '@/api/types'

interface TaskStats {
  total: number
  succeeded: number
  failed: number
  stopped: number
  avgDurationMs?: number
}

const loading = ref(false)
const tasks = ref<Task[]>([])
const statsMap = ref<Map<string, TaskStats>>(new Map())
const searchKeyword = ref('')
const filteredTasks = ref<Task[]>([])

function difficultyLabel(d: string) {
  const s = (d || '').toString().toLowerCase()
  if (s === 'easy') return '基础'
  if (s === 'medium') return '进阶'
  if (s === 'hard') return '高阶'
  return d || '-'
}

function formatDuration(ms: number | undefined | null) {
  if (ms == null) return '-'
  if (ms < 1000) return `${Math.round(ms)} ms`
  return `${(ms / 1000).toFixed(2)} s`
}

function applyFilter() {
  const kw = (searchKeyword.value || '').trim().toLowerCase()
  if (!kw) {
    filteredTasks.value = [...tasks.value]
    return
  }
  filteredTasks.value = tasks.value.filter(t => (t.name || '').toLowerCase().includes(kw))
}

async function loadTasksAndStats() {
  loading.value = true
  try {
    const list = await taskApi.getAllTasks()
    tasks.value = list || []
    filteredTasks.value = [...tasks.value]
    statsMap.value = new Map()
    if (!tasks.value.length) {
      loading.value = false
      return
    }
    await Promise.all(
      tasks.value.map(async (task) => {
        try {
          const stats = await executionTraceApi.getStats(task.id)
          statsMap.value.set(task.id, { ...stats })
        } catch {
          statsMap.value.set(task.id, { total: 0, succeeded: 0, failed: 0, stopped: 0 })
        }
      })
    )
    statsMap.value = new Map(statsMap.value)
  } catch (e) {
    console.error('加载执行统计失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(() => loadTasksAndStats())
</script>

<style scoped>
.statistics-container {
  padding: 18px;
  height: 100%;
  box-sizing: border-box;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background-color: #f8fafc;
}

.glass-panel {
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  padding: 18px 20px;
  margin-bottom: 20px;
}

.statistics-header .page-title {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 700;
  color: #0f172a;
}

.statistics-header .page-desc {
  margin: 0 0 14px;
  font-size: 13px;
  color: #475569;
}

.search-row {
  margin-top: 12px;
}

.search-input {
  max-width: 320px;
}

.statistics-content {
  flex: 1;
  min-height: 200px;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
}

.glass-card {
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(12px);
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.04);
  padding: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid rgba(0, 0, 0, 0.06);
}

.task-name {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}

.stats-grid-inner {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px 16px;
}

.stat-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
}

.stat-item.full-width {
  grid-column: 1 / -1;
}

.stat-label {
  color: #64748b;
}

.stat-value {
  font-weight: 600;
  color: #0f172a;
}

.stat-value.success {
  color: #00B578;
}

.stat-value.failed {
  color: #ff4d4f;
}

.stats-placeholder {
  padding: 12px 0;
  text-align: center;
}

.placeholder-text {
  font-size: 13px;
  color: #94a3b8;
}
</style>
