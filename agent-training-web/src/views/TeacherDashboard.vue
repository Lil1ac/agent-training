<template>
  <div class="teacher-dashboard">
    <header class="dashboard-header" role="banner">
      <h1 class="page-title">教师工作台</h1>
      <p class="page-desc">管理实训任务、查看执行统计，掌握整体学习情况。发布任务后，学生端的执行与统计将在此工作台查看。</p>
    </header>

    <div v-loading="loading" class="dashboard-body">
      <!-- KPI 行 -->
      <section class="kpi-section" aria-label="数据概览">
        <div class="kpi-row">
          <div class="kpi-card">
            <span class="kpi-accent" aria-hidden="true"></span>
            <div class="kpi-value" aria-label="任务总数">{{ overview?.taskCount ?? 0 }}</div>
            <div class="kpi-label">任务总数</div>
          </div>
          <div class="kpi-card">
            <span class="kpi-accent" aria-hidden="true"></span>
            <div class="kpi-value" aria-label="已发布任务">{{ overview?.publishedCount ?? 0 }}</div>
            <div class="kpi-label">已发布任务</div>
          </div>
          <div class="kpi-card">
            <span class="kpi-accent" aria-hidden="true"></span>
            <div class="kpi-value" aria-label="总执行次数">{{ overview?.totalRuns ?? 0 }}</div>
            <div class="kpi-label">总执行次数</div>
          </div>
          <div class="kpi-card kpi-card--highlight">
            <span class="kpi-accent" aria-hidden="true"></span>
            <div class="kpi-value" aria-label="整体成功率">{{ successRateText }}</div>
            <div class="kpi-label">整体成功率</div>
          </div>
          <div class="kpi-card">
            <span class="kpi-accent" aria-hidden="true"></span>
            <div class="kpi-value" aria-label="今日执行">{{ overview?.todayCount ?? 0 }}</div>
            <div class="kpi-label">今日执行</div>
          </div>
        </div>
      </section>

      <!-- 快捷入口 -->
      <nav class="quick-entries" aria-label="快捷操作">
        <router-link :to="{ name: 'workspace-pool-monitor' }" class="quick-card" aria-label="进入App池监控">
          <div class="quick-card-icon" aria-hidden="true">
            <el-icon :size="28"><Monitor /></el-icon>
          </div>
          <h3 class="quick-card-title">App池监控</h3>
          <p class="quick-card-desc">查看池负载、排队情况与槽位运维</p>
        </router-link>
        <router-link :to="{ name: 'workspace-statistics' }" class="quick-card" aria-label="进入执行统计">
          <div class="quick-card-icon" aria-hidden="true">
            <el-icon :size="28"><DataAnalysis /></el-icon>
          </div>
          <h3 class="quick-card-title">执行统计</h3>
          <p class="quick-card-desc">参与热力、调优效率与结果概览</p>
        </router-link>
        <router-link :to="{ name: 'workspace-task-manage' }" class="quick-card" aria-label="进入任务配置">
          <div class="quick-card-icon" aria-hidden="true">
            <el-icon :size="28"><EditPen /></el-icon>
          </div>
          <h3 class="quick-card-title">任务配置</h3>
          <p class="quick-card-desc">配置 Dify 应用、协议与答案图</p>
        </router-link>
      </nav>

      <!-- 近 N 日执行趋势 -->
      <section class="section trend-section" aria-labelledby="trend-title">
        <div class="section-head">
          <h3 id="trend-title" class="section-title">执行趋势</h3>
          <el-select v-model="trendDays" size="small" style="width: 100px" @change="loadOverview">
            <el-option label="近 7 日" :value="7" />
            <el-option label="近 14 日" :value="14" />
            <el-option label="近 30 日" :value="30" />
          </el-select>
        </div>
        <div class="chart-wrapper">
          <v-chart
            v-if="overview?.dailyStats?.length"
            class="echart trend-chart"
            :option="trendChartOption"
            autoresize
          />
          <el-empty v-else description="暂无执行数据" :image-size="60" class="chart-empty" />
        </div>
      </section>

      <!-- 已发布任务列表（支持拖拽调整学生端展示顺序） -->
      <section class="section task-section" aria-labelledby="task-title">
        <div class="task-section-head">
          <h3 id="task-title" class="section-title">已发布任务</h3>
          <el-button
            v-if="orderList.length > 0"
            size="small"
            type="primary"
            :loading="orderSaving"
            @click="saveOrder"
          >
            保存顺序
          </el-button>
        </div>
        <p class="task-section-desc">拖拽列表可调整学生端展示顺序。</p>
        <el-empty
          v-if="!loading && orderList.length === 0"
          description="暂无已发布任务，请先在任务配置中创建并发布"
          :image-size="80"
          class="task-empty"
        />
        <ul v-else class="task-list" role="list">
          <li
            v-for="(task, index) in orderList"
            :key="task.taskId"
            class="task-card task-card--draggable"
            :class="{ 'is-dragging': draggedOrderIndex === index }"
            draggable="true"
            @dragstart="onOrderDragStart($event, index)"
            @dragover.prevent
            @drop="onOrderDrop($event, index)"
          >
            <span class="task-card-handle" aria-hidden="true">
              <el-icon><Operation /></el-icon>
            </span>
            <div class="task-card-main">
              <span class="task-name" :title="task.taskName">{{ task.taskName || task.taskId }}</span>
              <span class="task-meta">执行 {{ task.total }} 次 · 成功率 {{ taskSuccessRateText(task) }}</span>
            </div>
            <div class="task-card-actions">
              <router-link
                :to="{ name: 'workspace-statistics', query: { taskId: task.taskId } }"
                class="action-link"
                @click.stop
              >
                执行统计
              </router-link>
              <router-link
                :to="{ name: 'workspace-task-manage', query: { taskId: task.taskId } }"
                class="action-link"
                @click.stop
              >
                任务配置
              </router-link>
            </div>
          </li>
        </ul>
      </section>

      <footer v-if="showStudentEntry" class="student-entry">
        <router-link :to="{ name: 'learning-dashboard' }" class="student-link">
          <el-icon class="student-link-icon"><Monitor /></el-icon>
          <span>进入学生端预览</span>
        </router-link>
      </footer>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { DataAnalysis, EditPen, Monitor, Operation } from '@element-plus/icons-vue'
import taskManageApi from '@/api/taskManageApi'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { LineChart } from 'echarts/charts'
import { TooltipComponent, GridComponent } from 'echarts/components'
import VChart from 'vue-echarts'
import executionTraceApi from '@/api/executionTraceApi'
import type { TeacherOverviewResponse, TaskOverviewItem } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'

use([CanvasRenderer, LineChart, TooltipComponent, GridComponent])

const { user } = useAuth()
const loading = ref(true)
const overview = ref<TeacherOverviewResponse | null>(null)
const trendDays = ref(7)

/** 用于拖拽排序的已发布任务列表（与 overview 同步，拖拽时仅改本地顺序） */
const orderList = ref<TaskOverviewItem[]>([])
const orderSaving = ref(false)
const draggedOrderIndex = ref<number | null>(null)

const showStudentEntry = computed(() => {
  const r = (user.value?.role ?? '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const publishedTasks = computed(() => {
  const list = overview.value?.tasks ?? []
  return list.filter(t => (t.publishStatus || '').toUpperCase() === 'PUBLISHED')
})

function syncOrderListFromOverview() {
  orderList.value = [...publishedTasks.value]
}

function onOrderDragStart(_e: DragEvent, index: number) {
  draggedOrderIndex.value = index
}

function onOrderDrop(_e: DragEvent, dropIndex: number) {
  const from = draggedOrderIndex.value
  if (from == null || from === dropIndex) {
    draggedOrderIndex.value = null
    return
  }
  const list = [...orderList.value]
  const [removed] = list.splice(from, 1)
  list.splice(dropIndex, 0, removed)
  orderList.value = list
  draggedOrderIndex.value = null
}

async function saveOrder() {
  const ids = orderList.value.map(t => t.taskId)
  if (ids.length === 0) return
  orderSaving.value = true
  try {
    await taskManageApi.updateOrder(ids)
    ElMessage.success('顺序已保存')
    overview.value = await executionTraceApi.getTeacherOverview(trendDays.value)
    syncOrderListFromOverview()
  } catch (e: any) {
    ElMessage.error(e?.message || '保存顺序失败')
  } finally {
    orderSaving.value = false
  }
}

const successRateText = computed(() => {
  const r = overview.value?.successRate
  if (r == null) return '—'
  return `${(r * 100).toFixed(1)}%`
})

function taskSuccessRateText(task: TaskOverviewItem) {
  const finished = task.succeeded + task.failed + task.stopped
  if (finished === 0) return '—'
  return `${((task.succeeded / finished) * 100).toFixed(1)}%`
}

const trendChartOption = computed(() => {
  const list = overview.value?.dailyStats ?? []
  const dates = list.map(d => d.date.slice(5))
  const counts = list.map(d => d.count)
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: '3%', right: '4%', bottom: '5%', top: '8%', containLabel: true },
    xAxis: { type: 'category', data: dates, boundaryGap: false },
    yAxis: { type: 'value' },
    series: [{
      name: '执行次数',
      type: 'line',
      data: counts,
      smooth: true,
      itemStyle: { color: '#00B578' },
      areaStyle: { color: 'rgba(0, 181, 120, 0.2)' }
    }]
  }
})

async function loadOverview() {
  loading.value = true
  try {
    overview.value = await executionTraceApi.getTeacherOverview(trendDays.value)
    syncOrderListFromOverview()
  } catch (e) {
    console.error('加载教师工作台概览失败', e)
  } finally {
    loading.value = false
  }
}

onMounted(loadOverview)
</script>

<style scoped>
.teacher-dashboard {
  --td-primary: #00b578;
  --td-primary-hover: #008f5e;
  --td-text: #1a1d21;
  --td-muted: #5c6370;
  --td-border: #e3e6e9;
  --td-bg: #ffffff;
  --td-bg-soft: #f6f7f9;
  --td-bg-page: #f2f4f6;
  --td-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
  --td-shadow-hover: 0 2px 8px rgba(0, 0, 0, 0.06);
  --td-transition: 180ms ease;
  padding: 24px 0;
  max-width: 1200px;
  width: 100%;
  margin: 0 auto;
  box-sizing: border-box;
  font-family: 'Fira Sans', -apple-system, BlinkMacSystemFont, sans-serif;
  background: var(--td-bg-page);
  min-height: 100%;
}

.dashboard-header {
  padding: 24px 28px;
  border-radius: 10px;
  margin-bottom: 24px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-left: 4px solid var(--td-primary);
  box-shadow: var(--td-shadow);
}

.page-title {
  font-size: 22px;
  font-weight: 600;
  color: var(--td-text);
  margin: 0 0 8px 0;
  letter-spacing: -0.02em;
}

.page-desc {
  font-size: 13px;
  color: var(--td-muted);
  margin: 0;
  line-height: 1.5;
  max-width: 52em;
}

.dashboard-body {
  min-height: 200px;
}

/* KPI 区块 */
.kpi-section {
  margin-bottom: 28px;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 18px;
}

.kpi-card {
  position: relative;
  padding: 20px 20px 20px 24px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: 12px;
  text-align: left;
  box-shadow: var(--td-shadow);
  transition: border-color var(--td-transition), box-shadow var(--td-transition);
}

.kpi-card:hover {
  border-color: var(--td-border);
  box-shadow: var(--td-shadow-hover);
}

.kpi-card--highlight .kpi-accent {
  background: var(--td-primary);
}

.kpi-accent {
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 4px;
  height: 32px;
  border-radius: 0 2px 2px 0;
  background: var(--td-muted);
  opacity: 0.6;
}

.kpi-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--td-text);
  margin-bottom: 4px;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
}

.kpi-label {
  font-size: 12px;
  color: var(--td-muted);
  font-weight: 500;
}

/* 快捷入口 */
.quick-entries {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 20px;
  margin-bottom: 32px;
}

.quick-card {
  display: flex;
  flex-direction: column;
  padding: 26px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: 14px;
  text-decoration: none;
  color: inherit;
  cursor: pointer;
  transition: border-color var(--td-transition), box-shadow var(--td-transition), background-color var(--td-transition);
}

.quick-card:hover {
  border-color: var(--td-border);
  box-shadow: var(--td-shadow-hover);
  background: var(--td-bg-soft);
}

.quick-card:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
}

.quick-card-icon {
  width: 48px;
  height: 48px;
  border-radius: 10px;
  background: var(--td-bg-soft);
  color: var(--td-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 16px;
  border: 1px solid var(--td-border);
}

.quick-card-title {
  font-size: 17px;
  font-weight: 600;
  color: var(--td-text);
  margin: 0 0 6px 0;
}

.quick-card-desc {
  font-size: 13px;
  color: var(--td-muted);
  margin: 0;
  line-height: 1.45;
}

/* 区块通用 */
.section {
  margin-bottom: 32px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.section-head .section-title {
  margin: 0;
}

.section-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--td-text);
  margin: 0 0 12px 0;
  padding-left: 10px;
  border-left: 3px solid var(--td-primary);
}

.task-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 4px;
}

.task-section-head .section-title {
  margin-bottom: 0;
}

.task-section-desc {
  font-size: 13px;
  color: var(--td-muted);
  margin: 0 0 14px 0;
}

.chart-wrapper {
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: 12px;
  padding: 20px;
  min-height: 220px;
  box-shadow: var(--td-shadow);
}

.trend-chart {
  width: 100%;
  height: 240px;
}

.chart-empty {
  padding: 32px 0;
}

.task-empty {
  padding: 40px 0;
}

.task-list {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.task-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: 12px;
  transition: border-color var(--td-transition), box-shadow var(--td-transition);
}

.task-card--draggable {
  cursor: grab;
}

.task-card--draggable:active {
  cursor: grabbing;
}

.task-card--draggable.is-dragging {
  opacity: 0.95;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  border-color: var(--td-primary);
}

.task-card:hover {
  border-color: var(--td-border);
  box-shadow: var(--td-shadow-hover);
}

.task-card-handle {
  color: var(--td-muted);
  margin-right: 14px;
  display: inline-flex;
  flex-shrink: 0;
}

.task-card-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  flex: 1;
}

.task-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--td-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.task-meta {
  font-size: 12px;
  color: var(--td-muted);
}

.task-card-actions {
  display: flex;
  gap: 16px;
  flex-shrink: 0;
}

.action-link {
  font-size: 13px;
  font-weight: 500;
  color: var(--td-primary);
  text-decoration: none;
  cursor: pointer;
  transition: color var(--td-transition);
}

.action-link:hover {
  color: var(--td-primary-hover);
}

.action-link:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
  border-radius: 4px;
}

/* 学生端入口 */
.student-entry {
  margin-top: 36px;
  padding-top: 28px;
  border-top: 1px solid var(--td-border);
}

.student-link {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--td-muted);
  text-decoration: none;
  cursor: pointer;
  padding: 10px 16px;
  border-radius: 10px;
  border: 1px solid var(--td-border);
  background: var(--td-bg);
  transition: color var(--td-transition), border-color var(--td-transition), background-color var(--td-transition);
}

.student-link:hover {
  color: var(--td-primary);
  border-color: var(--td-primary);
  background: var(--td-bg-soft);
}

.student-link:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
}

.student-link-icon {
  font-size: 18px;
}

@media (max-width: 1024px) {
  .kpi-row {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .teacher-dashboard {
    padding: 16px 0;
  }

  .dashboard-header {
    padding: 20px 20px;
  }

  .page-title {
    font-size: 22px;
  }

  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
    gap: 12px;
  }

  .quick-entries {
    grid-template-columns: 1fr;
  }

  .task-card {
    flex-wrap: wrap;
    gap: 12px;
  }

  .task-card-actions {
    width: 100%;
    justify-content: flex-end;
    padding-left: 38px;
  }
}

@media (max-width: 375px) {
  .kpi-row {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .teacher-dashboard {
    --td-transition: 0ms;
  }
}
</style>
