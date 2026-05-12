<template>
  <div class="teacher-dashboard" role="main" aria-label="教师工作台">
    <div class="dashboard-accent" aria-hidden="true"></div>
    <div class="dashboard-container">
      <!-- 欢迎头部 -->
      <header class="dashboard-header dash-anim" style="--anim-order: 0" role="banner">
        <div class="header-main">
          <div class="header-text">
            <h1 class="greeting">{{ greetingText }}</h1>
            <p class="page-desc">管理实训任务、查看执行统计，掌握整体学习情况。发布任务后，学生端的执行与统计将在此工作台查看。</p>
          </div>
          <div class="header-date">
            <span class="date-day">{{ currentDay }}</span>
            <span class="date-month">{{ currentMonth }}</span>
          </div>
        </div>
      </header>

      <div v-loading="loading" class="dashboard-body">
        <!-- KPI 数据行 -->
        <section class="kpi-section dash-anim" style="--anim-order: 1" aria-label="数据概览">
          <div class="kpi-row">
            <div class="kpi-card" tabindex="0" role="region" aria-label="任务总数">
              <div class="kpi-icon kpi-icon--tasks">
                <el-icon :size="22"><Document /></el-icon>
              </div>
              <div class="kpi-content">
                <div class="kpi-value">{{ overview?.taskCount ?? 0 }}</div>
                <div class="kpi-label">任务总数</div>
              </div>
            </div>
            <div class="kpi-card" tabindex="0" role="region" aria-label="已发布任务">
              <div class="kpi-icon kpi-icon--published">
                <el-icon :size="22"><Upload /></el-icon>
              </div>
              <div class="kpi-content">
                <div class="kpi-value">{{ overview?.publishedCount ?? 0 }}</div>
                <div class="kpi-label">已发布任务</div>
              </div>
            </div>
            <div class="kpi-card" tabindex="0" role="region" aria-label="总执行次数">
              <div class="kpi-icon kpi-icon--runs">
                <el-icon :size="22"><VideoPlay /></el-icon>
              </div>
              <div class="kpi-content">
                <div class="kpi-value">{{ overview?.totalRuns ?? 0 }}</div>
                <div class="kpi-label">总执行次数</div>
              </div>
            </div>
            <div class="kpi-card kpi-card--accent" tabindex="0" role="region" aria-label="整体成功率">
              <div class="kpi-icon kpi-icon--success">
                <el-icon :size="22"><TrendCharts /></el-icon>
              </div>
              <div class="kpi-content">
                <div class="kpi-value kpi-value--accent">{{ successRateText }}</div>
                <div class="kpi-label">整体成功率</div>
              </div>
            </div>
            <div class="kpi-card" tabindex="0" role="region" aria-label="今日执行">
              <div class="kpi-icon kpi-icon--today">
                <el-icon :size="22"><Clock /></el-icon>
              </div>
              <div class="kpi-content">
                <div class="kpi-value">{{ overview?.todayCount ?? 0 }}</div>
                <div class="kpi-label">今日执行</div>
                <div class="kpi-badge" v-if="overview?.todayCount">今日</div>
              </div>
            </div>
          </div>
        </section>

        <!-- 快捷入口 -->
        <nav class="quick-entries dash-anim" style="--anim-order: 2" aria-label="快捷操作">
          <router-link :to="{ name: 'workspace-pool-monitor' }" class="quick-card">
            <div class="quick-card-top">
              <div class="quick-card-icon quick-card-icon--monitor">
                <el-icon :size="24"><Monitor /></el-icon>
              </div>
              <span class="quick-card-arrow">
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
            <div class="quick-card-body">
              <h3 class="quick-card-title">App 池监控</h3>
              <p class="quick-card-desc">查看池负载、排队情况与槽位运维</p>
            </div>
          </router-link>
          <router-link :to="{ name: 'workspace-statistics' }" class="quick-card">
            <div class="quick-card-top">
              <div class="quick-card-icon quick-card-icon--stats">
                <el-icon :size="24"><DataAnalysis /></el-icon>
              </div>
              <span class="quick-card-arrow">
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
            <div class="quick-card-body">
              <h3 class="quick-card-title">执行统计</h3>
              <p class="quick-card-desc">参与热力、调优效率与结果概览</p>
            </div>
          </router-link>
          <router-link :to="{ name: 'workspace-task-manage' }" class="quick-card">
            <div class="quick-card-top">
              <div class="quick-card-icon quick-card-icon--config">
                <el-icon :size="24"><EditPen /></el-icon>
              </div>
              <span class="quick-card-arrow">
                <el-icon><ArrowRight /></el-icon>
              </span>
            </div>
            <div class="quick-card-body">
              <h3 class="quick-card-title">任务配置</h3>
              <p class="quick-card-desc">配置 Dify 应用、协议与答案图</p>
            </div>
          </router-link>
        </nav>

        <!-- 双栏布局：执行趋势 + 快捷概览 -->
        <div class="dashboard-grid dash-anim" style="--anim-order: 3">
          <!-- 近 N 日执行趋势 -->
          <section class="section-card trend-section" aria-labelledby="trend-title">
            <div class="section-card-head">
              <h3 id="trend-title" class="section-card-title">执行趋势</h3>
              <el-select v-model="trendDays" size="small" style="width: 110px" @change="loadOverview">
                <el-option label="近 7 日" :value="7" />
                <el-option label="近 14 日" :value="14" />
                <el-option label="近 30 日" :value="30" />
              </el-select>
            </div>
            <div class="trend-chart-wrap">
              <v-chart
                v-if="overview?.dailyStats?.length"
                class="echart trend-chart"
                :option="trendChartOption"
                autoresize
              />
              <div v-else class="chart-empty-state">
                <el-icon :size="40"><Picture /></el-icon>
                <span>暂无执行数据，发布任务后学生完成实验将在此展示</span>
              </div>
            </div>
          </section>

          <!-- 右侧概览：已发布任务摘要 -->
          <aside class="section-card task-summary-card" aria-labelledby="summary-title">
            <div class="section-card-head">
              <h3 id="summary-title" class="section-card-title">任务概览</h3>
              <router-link :to="{ name: 'workspace-task-manage' }" class="inline-link">全部任务</router-link>
            </div>
            <template v-if="!loading && orderList.length === 0">
              <div class="chart-empty-state">
                <el-icon :size="40"><Folder /></el-icon>
                <span>暂无已发布任务</span>
              </div>
            </template>
            <template v-else>
              <div class="task-summary-list">
                <div
                  v-for="task in orderList.slice(0, 5)"
                  :key="task.taskId"
                  class="task-summary-item"
                >
                  <div class="task-summary-rank" :class="rankColorClass(task)">
                    <span class="task-summary-rate">{{ taskSuccessRateText(task) }}</span>
                    <span class="task-summary-rate-label">成功率</span>
                  </div>
                  <div class="task-summary-info">
                    <span class="task-summary-name">{{ task.taskName || task.taskId }}</span>
                    <span class="task-summary-meta">执行 {{ task.total }} 次</span>
                  </div>
                </div>
              </div>
              <div v-if="orderList.length > 5" class="task-summary-more">
                还有 {{ orderList.length - 5 }} 个任务
              </div>
            </template>
          </aside>
        </div>

        <!-- 已发布任务列表（支持拖拽排序） -->
        <section class="section-card task-list-section dash-anim" style="--anim-order: 4" aria-labelledby="task-title">
          <div class="section-card-head">
            <div class="section-card-title-row">
              <h3 id="task-title" class="section-card-title">已发布任务</h3>
              <span class="task-count-badge">{{ orderList.length }}</span>
            </div>
            <div class="section-card-head-actions">
              <span class="task-drag-hint" v-if="orderList.length > 0">
                <el-icon><Rank /></el-icon>
                拖拽调整顺序
              </span>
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
          </div>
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
              class="task-card"
              :class="{ 'is-dragging': draggedOrderIndex === index }"
              draggable="true"
              @dragstart="onOrderDragStart($event, index)"
              @dragover.prevent
              @dragend="onDragEnd"
              @drop="onOrderDrop($event, index)"
            >
              <span class="task-card-index">{{ index + 1 }}</span>
              <span class="task-card-handle" aria-label="拖拽排序">
                <el-icon :size="16"><Rank /></el-icon>
              </span>
              <div class="task-card-main">
                <span class="task-name" :title="task.taskName">{{ task.taskName || task.taskId }}</span>
                <div class="task-meta">
                  <span class="task-meta-item">
                    <el-icon :size="13"><VideoPlay /></el-icon>
                    {{ task.total }} 次执行
                  </span>
                  <span class="task-meta-divider">·</span>
                  <span class="task-meta-item" :class="taskSuccessRateMetaClass(task)">
                    成功率 {{ taskSuccessRateText(task) }}
                  </span>
                </div>
              </div>
              <div class="task-card-bar" v-if="task.total > 0">
                <span
                  class="task-card-bar-fill"
                  :style="{ width: taskSuccessRatePercent(task) }"
                ></span>
              </div>
              <div class="task-card-actions">
                <router-link
                  :to="{ name: 'workspace-statistics', query: { taskId: task.taskId } }"
                  class="action-link"
                  @click.stop
                >
                  <el-icon :size="14"><DataAnalysis /></el-icon>
                  统计
                </router-link>
                <router-link
                  :to="{ name: 'workspace-task-manage', query: { taskId: task.taskId } }"
                  class="action-link"
                  @click.stop
                >
                  <el-icon :size="14"><Setting /></el-icon>
                  配置
                </router-link>
              </div>
            </li>
          </ul>
        </section>

        <!-- 学生端入口 -->
        <footer v-if="showStudentEntry" class="student-entry dash-anim" style="--anim-order: 5">
          <router-link :to="{ name: 'learning-dashboard' }" class="student-link">
            <div class="student-link-icon-wrap">
              <el-icon :size="18"><Monitor /></el-icon>
            </div>
            <span>进入学生端预览</span>
            <el-icon class="student-link-arrow"><ArrowRight /></el-icon>
          </router-link>
        </footer>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import {
  DataAnalysis, EditPen, Monitor, ArrowRight, Document,
  Upload, VideoPlay, TrendCharts, Clock, Picture, Folder,
  Rank, Setting
} from '@element-plus/icons-vue'
import taskManageApi from '@/api/taskManageApi'
import { use } from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import { LineChart } from 'echarts/charts'
import { TooltipComponent, GridComponent } from 'echarts/components'
import { LegacyGridContainLabel } from 'echarts/features'
import VChart from 'vue-echarts'
import executionTraceApi from '@/api/executionTraceApi'
import type { TeacherOverviewResponse, TaskOverviewItem } from '@/api/executionTraceApi'
import useAuth from '@/composables/useAuth'

use([CanvasRenderer, LineChart, TooltipComponent, GridComponent, LegacyGridContainLabel])

const { user } = useAuth()
const loading = ref(true)
const overview = ref<TeacherOverviewResponse | null>(null)
const trendDays = ref(7)

const orderList = ref<TaskOverviewItem[]>([])
const orderSaving = ref(false)
const draggedOrderIndex = ref<number | null>(null)

const showStudentEntry = computed(() => {
  const r = (user.value?.role ?? '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const greetingText = computed(() => {
  const hour = new Date().getHours()
  let prefix = '上午好'
  if (hour >= 14 && hour < 18) prefix = '下午好'
  else if (hour >= 18 || hour < 6) prefix = '晚上好'
  const name = user.value?.username || ''
  return `${prefix}${name ? '，' + name : ''}`
})

const currentDay = computed(() => {
  const d = new Date()
  return d.getDate().toString().padStart(2, '0')
})

const currentMonth = computed(() => {
  const d = new Date()
  const months = ['一月', '二月', '三月', '四月', '五月', '六月',
    '七月', '八月', '九月', '十月', '十一月', '十二月']
  return `${months[d.getMonth()]} ${d.getFullYear()}`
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

function onDragEnd() {
  draggedOrderIndex.value = null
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

function taskSuccessRatePercent(task: TaskOverviewItem) {
  const finished = task.succeeded + task.failed + task.stopped
  if (finished === 0) return '0%'
  return `${((task.succeeded / finished) * 100).toFixed(1)}%`
}

function taskSuccessRateMetaClass(task: TaskOverviewItem) {
  const finished = task.succeeded + task.failed + task.stopped
  if (finished === 0) return ''
  const rate = task.succeeded / finished
  if (rate >= 0.8) return 'is-good'
  if (rate >= 0.5) return 'is-medium'
  return 'is-bad'
}

function rankColorClass(task: TaskOverviewItem) {
  const finished = task.succeeded + task.failed + task.stopped
  if (finished === 0) return 'is-none'
  const rate = task.succeeded / finished
  if (rate >= 0.8) return 'is-good'
  if (rate >= 0.5) return 'is-medium'
  return 'is-bad'
}

const trendChartOption = computed(() => {
  const list = overview.value?.dailyStats ?? []
  const dates = list.map(d => d.date.slice(5))
  const counts = list.map(d => d.count)
  return {
    tooltip: {
      trigger: 'axis',
      backgroundColor: '#fff',
      borderColor: '#e8ecf0',
      borderWidth: 1,
      textStyle: { color: '#1a1a1a', fontSize: 13 },
      boxShadow: '0 4px 16px rgba(0,0,0,0.08)'
    },
    grid: { left: '1%', right: '3%', bottom: '3%', top: '6%', containLabel: true },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: false,
      axisLine: { lineStyle: { color: '#e8ecf0' } },
      axisTick: { show: false },
      axisLabel: { color: '#5c6b7a', fontSize: 11 }
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#f2f4f6', type: 'dashed' } },
      axisLabel: { color: '#5c6b7a', fontSize: 11 }
    },
    series: [{
      name: '执行次数',
      type: 'line',
      data: counts,
      smooth: true,
      symbol: 'circle',
      symbolSize: 6,
      lineStyle: { color: '#00B578', width: 2.5 },
      itemStyle: {
        color: '#00B578',
        borderColor: '#fff',
        borderWidth: 2
      },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0, y: 0, x2: 0, y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(0, 181, 120, 0.22)' },
            { offset: 1, color: 'rgba(0, 181, 120, 0.02)' }
          ]
        }
      }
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
  --td-primary-soft: rgba(0, 181, 120, 0.08);
  --td-primary-hover: #008f5e;
  --td-text: var(--text-color);
  --td-text-strong: var(--text-color);
  --td-muted: var(--text-color-secondary);
  --td-border: var(--card-border);
  --td-bg: var(--card-bg);
  --td-bg-soft: var(--panel-bg);
  --td-bg-page: var(--bg-color);
  --td-radius: 12px;
  --td-radius-sm: 8px;
  --td-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  --td-shadow-hover: 0 4px 16px rgba(0, 0, 0, 0.06);
  --td-shadow-lg: 0 8px 32px rgba(0, 0, 0, 0.08);
  --td-transition: 200ms cubic-bezier(0.4, 0, 0.2, 1);
  min-height: 100%;
  background: var(--td-bg-page);
  position: relative;
  font-family: var(--font-body);
}

.dashboard-accent {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: linear-gradient(90deg, var(--td-primary), #26c28d, #00d68f);
  z-index: 0;
}

.dashboard-container {
  position: relative;
  z-index: 1;
  max-width: 1160px;
  margin: 0 auto;
  padding: 28px 24px 40px;
}

/* ===== 入场动效 ===== */
.dash-anim {
  opacity: 0;
  animation: dashFadeIn 0.4s cubic-bezier(0.4, 0, 0.2, 1) forwards;
  animation-delay: calc(var(--anim-order, 0) * 0.08s);
}

@keyframes dashFadeIn {
  from {
    opacity: 0;
    transform: translateY(14px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .dash-anim {
    animation: none;
    opacity: 1;
  }
}

/* ===== 头部 ===== */
.dashboard-header {
  margin-bottom: 28px;
}

.header-main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  padding: 28px 32px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: var(--td-radius);
  box-shadow: var(--td-shadow);
}

.header-text {
  flex: 1;
  min-width: 0;
}

.greeting {
  font-family: var(--font-display);
  font-size: 1.375rem;
  font-weight: 600;
  color: var(--td-text-strong);
  margin: 0 0 8px 0;
  letter-spacing: -0.01em;
}

.page-desc {
  font-size: 0.8125rem;
  color: var(--td-muted);
  margin: 0;
  line-height: 1.6;
  max-width: 52em;
}

.header-date {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-width: 72px;
  padding: 12px 18px;
  background: var(--td-primary-soft);
  border-radius: var(--td-radius-sm);
  border: 1px solid rgba(0, 181, 120, 0.15);
  flex-shrink: 0;
}

.date-day {
  font-size: 1.625rem;
  font-weight: 700;
  color: var(--td-primary);
  line-height: 1;
  letter-spacing: -0.02em;
}

.date-month {
  font-size: 0.6875rem;
  color: var(--td-muted);
  margin-top: 3px;
  letter-spacing: 0.03em;
}

/* ===== KPI 卡片 ===== */
.kpi-section {
  margin-bottom: 28px;
}

.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
}

.kpi-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 16px;
  padding: 22px 20px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: var(--td-radius);
  box-shadow: var(--td-shadow);
  transition: border-color var(--td-transition), box-shadow var(--td-transition), transform var(--td-transition);
  cursor: default;
}

.kpi-card:hover {
  border-color: rgba(0, 181, 120, 0.25);
  box-shadow: var(--td-shadow-hover);
  transform: translateY(-1px);
}

.kpi-card--accent {
  border-color: rgba(0, 181, 120, 0.35);
  background: linear-gradient(135deg, rgba(0, 181, 120, 0.06) 0%, rgba(0, 181, 120, 0.02) 60%, rgba(56, 189, 248, 0.04) 100%);
  box-shadow: 0 2px 12px rgba(0, 181, 120, 0.08), var(--td-shadow);
}

.kpi-card--accent:hover {
  border-color: var(--td-primary);
  box-shadow: 0 4px 20px rgba(0, 181, 120, 0.14), var(--td-shadow-hover);
}

.kpi-icon {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.kpi-icon--tasks {
  background: rgba(59, 130, 246, 0.1);
  color: #3b82f6;
}

.kpi-icon--published {
  background: rgba(139, 92, 246, 0.1);
  color: #8b5cf6;
}

.kpi-icon--runs {
  background: rgba(245, 158, 11, 0.1);
  color: #f59e0b;
}

.kpi-icon--success {
  background: linear-gradient(135deg, rgba(0, 181, 120, 0.15), rgba(56, 189, 248, 0.12));
  color: #00b578;
  box-shadow: 0 0 12px rgba(0, 181, 120, 0.12);
}

.kpi-icon--today {
  background: rgba(14, 165, 233, 0.1);
  color: #0ea5e9;
}

.kpi-content {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.kpi-value {
  font-size: 1.5rem;
  font-weight: 700;
  color: var(--td-text-strong);
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
}

.kpi-value--accent {
  color: #009a63;
  font-weight: 800;
}

.kpi-label {
  font-size: 0.75rem;
  color: var(--td-muted);
  font-weight: 500;
}

.kpi-badge {
  position: absolute;
  top: 10px;
  right: 12px;
  font-size: 0.625rem;
  font-weight: 600;
  color: #0ea5e9;
  background: rgba(14, 165, 233, 0.1);
  padding: 2px 8px;
  border-radius: 20px;
  letter-spacing: 0.02em;
}

/* ===== 快捷入口 ===== */
.quick-entries {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 18px;
  margin-bottom: 28px;
}

.quick-card {
  display: flex;
  flex-direction: column;
  padding: 24px;
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: var(--td-radius);
  text-decoration: none;
  color: inherit;
  cursor: pointer;
  transition: border-color var(--td-transition), box-shadow var(--td-transition), transform var(--td-transition);
}

.quick-card:hover {
  border-color: rgba(0, 181, 120, 0.3);
  box-shadow: var(--td-shadow-hover);
  transform: translateY(-2px);
}

.quick-card:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
}

.quick-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 18px;
}

.quick-card-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.quick-card-icon--monitor {
  background: linear-gradient(135deg, rgba(0, 181, 120, 0.12), rgba(0, 181, 120, 0.06));
  color: var(--td-primary);
}

.quick-card-icon--stats {
  background: linear-gradient(135deg, rgba(59, 130, 246, 0.12), rgba(59, 130, 246, 0.06));
  color: #3b82f6;
}

.quick-card-icon--config {
  background: linear-gradient(135deg, rgba(139, 92, 246, 0.12), rgba(139, 92, 246, 0.06));
  color: #8b5cf6;
}

.quick-card-arrow {
  color: var(--td-muted);
  font-size: 16px;
  opacity: 0;
  transform: translateX(-4px);
  transition: opacity var(--td-transition), transform var(--td-transition), color var(--td-transition);
}

.quick-card:hover .quick-card-arrow {
  opacity: 1;
  transform: translateX(0);
  color: var(--td-primary);
}

.quick-card-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.quick-card-title {
  font-size: 1rem;
  font-weight: 600;
  color: var(--td-text-strong);
  margin: 0;
  letter-spacing: -0.01em;
}

.quick-card-desc {
  font-size: 0.75rem;
  color: var(--td-muted);
  margin: 0;
  line-height: 1.4;
}

/* ===== 通用区块卡片 ===== */
.section-card {
  background: var(--td-bg);
  border: 1px solid var(--td-border);
  border-radius: var(--td-radius);
  box-shadow: var(--td-shadow);
  overflow: hidden;
}

.section-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 24px;
  border-bottom: 1px solid var(--td-border);
}

.section-card-title {
  font-size: 0.9375rem;
  font-weight: 600;
  color: var(--td-text-strong);
  margin: 0;
  letter-spacing: -0.01em;
}

.section-card-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.section-card-head-actions {
  display: flex;
  align-items: center;
  gap: 14px;
}

.task-count-badge {
  font-size: 0.6875rem;
  font-weight: 600;
  color: var(--td-primary);
  background: var(--td-primary-soft);
  padding: 3px 10px;
  border-radius: 20px;
}

.task-drag-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 0.6875rem;
  color: var(--td-muted);
}

.inline-link {
  font-size: 0.8125rem;
  font-weight: 500;
  color: var(--td-primary);
  text-decoration: none;
  cursor: pointer;
  transition: color var(--td-transition);
}

.inline-link:hover {
  color: var(--td-primary-hover);
}

/* ===== 双栏布局 ===== */
.dashboard-grid {
  display: grid;
  grid-template-columns: 3fr 2fr;
  gap: 18px;
  margin-bottom: 28px;
}

.trend-section {
  min-height: 0;
}

.trend-chart-wrap {
  padding: 20px 24px;
  min-height: 260px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.trend-chart {
  width: 100%;
  height: 250px;
}

.chart-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 40px 20px;
  color: var(--td-muted);
  font-size: 0.8125rem;
  text-align: center;
}

.chart-empty-state .el-icon {
  opacity: 0.4;
}

/* ===== 任务概览侧栏 ===== */
.task-summary-card {
  min-height: 0;
}

.task-summary-list {
  padding: 8px 24px;
  display: flex;
  flex-direction: column;
}

.task-summary-item {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 0;
  border-bottom: 1px solid var(--td-border);
}

.task-summary-item:last-child {
  border-bottom: none;
}

.task-summary-rank {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  border-radius: 10px;
  flex-shrink: 0;
}

.task-summary-rank.is-good {
  background: var(--td-primary-soft);
}

.task-summary-rank.is-medium {
  background: rgba(245, 158, 11, 0.1);
}

.task-summary-rank.is-bad {
  background: rgba(239, 68, 68, 0.08);
}

.task-summary-rank.is-none {
  background: var(--td-bg-soft);
}

.task-summary-rate {
  font-size: 0.9375rem;
  font-weight: 700;
  color: var(--td-text-strong);
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.task-summary-rate-label {
  font-size: 0.5625rem;
  color: var(--td-muted);
  margin-top: 1px;
}

.task-summary-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.task-summary-name {
  font-size: 0.8125rem;
  font-weight: 600;
  color: var(--td-text-strong);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.task-summary-meta {
  font-size: 0.6875rem;
  color: var(--td-muted);
}

.task-summary-more {
  padding: 12px 24px 16px;
  font-size: 0.75rem;
  color: var(--td-muted);
  text-align: center;
}

/* ===== 任务列表 ===== */
.task-list-section {
  margin-bottom: 28px;
}

.task-empty {
  padding: 48px 0;
}

.task-list {
  list-style: none;
  padding: 12px 24px 20px;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.task-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 18px;
  background: var(--td-bg-soft);
  border: 1px solid transparent;
  border-radius: var(--td-radius-sm);
  transition: border-color var(--td-transition), box-shadow var(--td-transition), background-color var(--td-transition);
  cursor: grab;
  position: relative;
}

.task-card:active {
  cursor: grabbing;
}

.task-card:hover {
  border-color: var(--td-border);
  box-shadow: var(--td-shadow);
  background: var(--td-bg);
}

.task-card.is-dragging {
  opacity: 0.7;
  border-color: var(--td-primary);
  box-shadow: var(--td-shadow-lg);
  background: var(--td-bg);
}

.task-card-index {
  width: 22px;
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--td-muted);
  text-align: center;
  flex-shrink: 0;
}

.task-card-handle {
  color: var(--td-muted);
  display: inline-flex;
  flex-shrink: 0;
  cursor: grab;
  padding: 2px;
  border-radius: 4px;
  transition: color var(--td-transition);
}

.task-card:hover .task-card-handle {
  color: var(--td-text);
}

.task-card-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  flex: 1;
}

.task-name {
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--td-text-strong);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.task-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 0.6875rem;
  color: var(--td-muted);
}

.task-meta-item {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.task-meta-item.is-good { color: var(--td-primary); }
.task-meta-item.is-medium { color: #f59e0b; }
.task-meta-item.is-bad { color: #ef4444; }

.task-meta-divider {
  color: var(--td-border);
  user-select: none;
}

.task-card-bar {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: var(--td-border);
  border-radius: 0 0 var(--td-radius-sm) var(--td-radius-sm);
  overflow: hidden;
}

.task-card-bar-fill {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, var(--td-primary), #26c28d);
  border-radius: 0 0 0 var(--td-radius-sm);
  transition: width 0.6s cubic-bezier(0.4, 0, 0.2, 1);
}

.task-card-actions {
  display: flex;
  gap: 12px;
  flex-shrink: 0;
}

.action-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 0.75rem;
  font-weight: 500;
  color: var(--td-muted);
  text-decoration: none;
  cursor: pointer;
  padding: 4px 10px;
  border-radius: 6px;
  transition: color var(--td-transition), background-color var(--td-transition);
}

.action-link:hover {
  color: var(--td-primary);
  background: var(--td-primary-soft);
}

.action-link:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
}

/* ===== 学生端入口 ===== */
.student-entry {
  padding-top: 8px;
}

.student-link {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 0.875rem;
  font-weight: 500;
  color: var(--td-muted);
  text-decoration: none;
  cursor: pointer;
  padding: 12px 18px;
  border-radius: var(--td-radius-sm);
  border: 1px solid var(--td-border);
  background: var(--td-bg);
  transition: color var(--td-transition), border-color var(--td-transition), background-color var(--td-transition), box-shadow var(--td-transition);
}

.student-link:hover {
  color: var(--td-primary);
  border-color: rgba(0, 181, 120, 0.3);
  background: var(--td-primary-soft);
  box-shadow: var(--td-shadow);
}

.student-link:focus-visible {
  outline: 2px solid var(--td-primary);
  outline-offset: 2px;
}

.student-link-icon-wrap {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  background: var(--td-primary-soft);
  color: var(--td-primary);
  display: flex;
  align-items: center;
  justify-content: center;
}

.student-link-arrow {
  font-size: 14px;
  opacity: 0;
  transform: translateX(-4px);
  transition: opacity var(--td-transition), transform var(--td-transition);
}

.student-link:hover .student-link-arrow {
  opacity: 1;
  transform: translateX(0);
}

/* ===== 暗色模式适配 ===== */
html.dark .kpi-card--accent {
  background: linear-gradient(135deg, rgba(63, 185, 80, 0.08) 0%, rgba(63, 185, 80, 0.03) 60%, rgba(56, 189, 248, 0.05) 100%);
  border-color: rgba(63, 185, 80, 0.22);
  box-shadow: 0 2px 14px rgba(63, 185, 80, 0.06), var(--td-shadow);
}

html.dark .kpi-card--accent:hover {
  border-color: #3fb950;
  box-shadow: 0 4px 22px rgba(63, 185, 80, 0.12), var(--td-shadow-hover);
}

html.dark .kpi-icon--success {
  background: linear-gradient(135deg, rgba(63, 185, 80, 0.18), rgba(56, 189, 248, 0.14));
  color: #3fb950;
  box-shadow: 0 0 14px rgba(63, 185, 80, 0.14);
}

html.dark .kpi-value--accent {
  color: #3fb950;
}

/* ===== 响应式 ===== */
@media (max-width: 1100px) {
  .kpi-row {
    grid-template-columns: repeat(3, 1fr);
  }

  .dashboard-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .dashboard-container {
    padding: 20px 16px;
  }

  .header-main {
    padding: 22px 20px;
    flex-direction: column;
  }

  .header-date {
    align-self: flex-start;
  }

  .greeting {
    font-size: 1.25rem;
  }

  .kpi-row {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }

  .kpi-card {
    padding: 16px;
    gap: 12px;
  }

  .kpi-icon {
    width: 38px;
    height: 38px;
  }

  .quick-entries {
    grid-template-columns: 1fr;
    gap: 12px;
  }

  .task-card {
    flex-wrap: wrap;
    gap: 10px;
  }

  .task-card-actions {
    width: 100%;
    justify-content: flex-end;
    padding-left: 28px;
  }

  .section-card-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .task-drag-hint {
    display: none;
  }
}

@media (max-width: 400px) {
  .kpi-row {
    grid-template-columns: 1fr;
  }
}
</style>
