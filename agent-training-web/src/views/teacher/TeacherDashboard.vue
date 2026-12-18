<template>
  <div v-loading="loading" class="teacher-dashboard">
    <header class="overview-heading">
      <p class="today"><el-icon><Calendar /></el-icon>{{ todayLabel }}</p>
      <nav class="overview-actions" aria-label="教学操作">
        <router-link v-if="showStudentEntry" :to="{ name: 'learning-dashboard' }"><el-icon><Monitor /></el-icon>学生端预览</router-link>
        <router-link class="primary-link" :to="{ name: 'workspace-task-manage' }"><el-icon><EditPen /></el-icon>配置任务</router-link>
      </nav>
    </header>

    <TeacherMetricStrip label="教学指标" :items="metrics" />

    <div class="overview-content">
      <section class="overview-panel trend-panel" aria-labelledby="trend-title">
        <header class="panel-heading">
          <h3 id="trend-title">执行趋势</h3>
          <el-select v-model="trendDays" :disabled="orderSaving" aria-label="趋势时间范围" @change="loadOverview">
            <el-option v-for="days in [7, 14, 30]" :key="days" :value="days" :label="'近 ' + days + ' 日'" />
          </el-select>
        </header>
        <div class="trend-frame">
          <v-chart v-if="overview?.dailyStats?.length" class="trend-chart" :option="trendChartOption" autoresize />
          <div v-else-if="!loading" class="overview-empty">
            <el-icon><TrendCharts /></el-icon>
            <p>当前时段暂无执行记录</p>
          </div>
        </div>
        <router-link class="panel-link" :to="{ name: 'workspace-statistics' }">查看执行统计 <el-icon><ArrowRight /></el-icon></router-link>
      </section>

      <section class="overview-panel task-panel" aria-labelledby="task-title">
        <header class="panel-heading">
          <h3 id="task-title">已发布任务 <span v-if="overview">{{ orderList.length }}</span></h3>
          <el-button v-if="orderList.length > 1" :type="orderChanged ? 'primary' : 'default'" :disabled="!orderChanged" :loading="orderSaving" @click="saveOrder">保存顺序</el-button>
        </header>
        <ul v-if="orderList.length" class="published-list">
          <li v-for="(task, index) in orderList" :key="task.taskId" :class="{ dragging: draggedOrderIndex === index }"
            :draggable="!orderSaving" @dragstart="onOrderDragStart($event, index)" @dragover.prevent @dragend="onDragEnd" @drop="onOrderDrop($event, index)">
            <el-icon class="task-handle" title="拖动调整顺序"><Rank /></el-icon>
            <div class="published-main">
              <router-link :to="{ name: 'workspace-task-manage', query: { taskId: task.taskId } }">{{ task.taskName || task.taskId }}</router-link>
              <span>{{ task.total }} 次执行 · 成功率 {{ taskSuccessRateText(task) }}</span>
            </div>
            <div v-if="orderList.length > 1" class="order-buttons">
              <button type="button" :disabled="orderSaving || index === 0" :aria-label="'上移' + task.taskName" title="上移" @click="moveOrder(index, index - 1)"><el-icon><ArrowUp /></el-icon></button>
              <button type="button" :disabled="orderSaving || index === orderList.length - 1" :aria-label="'下移' + task.taskName" title="下移" @click="moveOrder(index, index + 1)"><el-icon><ArrowDown /></el-icon></button>
            </div>
            <router-link class="task-stat-link" :aria-label="'查看' + task.taskName + '统计'" title="查看统计" :to="{ name: 'workspace-statistics', query: { taskId: task.taskId } }">
              <el-icon><DataAnalysis /></el-icon>
            </router-link>
          </li>
        </ul>
        <div v-else-if="!loading" class="overview-empty">
          <el-icon><Folder /></el-icon><p>暂无已发布任务</p>
          <router-link class="panel-link" :to="{ name: 'workspace-task-manage' }">前往任务配置 <el-icon><ArrowRight /></el-icon></router-link>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useChartPalette } from '@/composables/useChartPalette'
import TeacherMetricStrip from '@/components/teacher/TeacherMetricStrip.vue'
import { ElMessage } from 'element-plus'
import {
  ArrowDown, ArrowRight, ArrowUp, Calendar, DataAnalysis, EditPen, Folder, Monitor, Rank, TrendCharts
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

const todayLabel = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric', month: 'long', day: 'numeric', weekday: 'long'
}).format(new Date())

const publishedTasks = computed(() => {
  const list = overview.value?.tasks ?? []
  return list.filter(t => (t.publishStatus || '').toUpperCase() === 'PUBLISHED')
})

// 只有顺序实际变化时才允许保存，避免重复提交原本的排序。
const orderChanged = computed(() =>
  orderList.value.some((task, index) => task.taskId !== publishedTasks.value[index]?.taskId)
)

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
  moveOrder(from, dropIndex)
  draggedOrderIndex.value = null
}

// 拖动和键盘按钮共享同一份待保存顺序。
function moveOrder(from: number, to: number) {
  if (orderSaving.value || to < 0 || to >= orderList.value.length) return
  const list = [...orderList.value]
  const [moved] = list.splice(from, 1)
  list.splice(to, 0, moved)
  orderList.value = list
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

const metrics = computed(() => [
  { label: '今日执行', value: overview.value?.todayCount ?? '—' },
  { label: '总执行次数', value: overview.value?.totalRuns ?? '—' },
  { label: '整体成功率', value: successRateText.value },
  { label: '任务总数', value: overview.value?.taskCount ?? '—' },
  { label: '已发布任务', value: overview.value?.publishedCount ?? '—' }
])

const palette = useChartPalette()

const trendChartOption = computed(() => {
  const list = overview.value?.dailyStats ?? []
  const dates = list.map(d => d.date.slice(5))
  const counts = list.map(d => d.count)
  return {
    animation: palette.value.animation,
    tooltip: { ...palette.value.tooltip, trigger: 'axis' },
    grid: { left: 6, right: 22, bottom: 6, top: 14, containLabel: true },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: false,
      axisLine: { lineStyle: { color: palette.value.grid } },
      axisTick: { show: false },
      axisLabel: { color: palette.value.muted, fontSize: 11, hideOverlap: true, showMaxLabel: true }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: palette.value.grid, type: 'dashed' } },
      axisLabel: { color: palette.value.muted, fontSize: 11 }
    },
    series: [{
      name: '执行次数',
      type: 'line',
      data: counts,
      smooth: 0.18,
      symbol: 'circle',
      symbolSize: 6,
      lineStyle: { color: palette.value.primary, width: 2.5 },
      itemStyle: {
        color: palette.value.primary,
        borderColor: palette.value.surface,
        borderWidth: 2
      },
      areaStyle: { color: palette.value.primary, opacity: 0.09 }
    }]
  }
})

async function loadOverview() {
  loading.value = true
  try {
    const next = await executionTraceApi.getTeacherOverview(trendDays.value)
    // 切换时间段只更新指标，保留未保存的顺序，同时移除已下架的任务。
    const previous = orderChanged.value ? orderList.value : []
    overview.value = next
    const remaining = new Map(publishedTasks.value.map(task => [task.taskId, task]))
    const sorted: TaskOverviewItem[] = []
    for (const task of previous) {
      const fresh = remaining.get(task.taskId)
      if (fresh) sorted.push(fresh)
      remaining.delete(task.taskId)
    }
    orderList.value = [...sorted, ...remaining.values()]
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
  display: grid;
  align-content: start;
  gap: var(--portal-gap);
  max-width: 1530px;
  margin-inline: auto;
  color: var(--student-text);
  box-sizing: border-box;
  padding: var(--portal-gutter);
}
.overview-heading, .panel-heading, .overview-actions, .today, .overview-actions a, .panel-link {
  display: flex;
  align-items: center;
}
.overview-heading, .panel-heading { justify-content: space-between; gap: 12px; }
.today { margin: 0; color: var(--student-muted); gap: 6px; font-size: 13px; }
.overview-actions { gap: 8px; flex-wrap: wrap; }
.overview-actions a, .task-stat-link {
  min-height: 34px;
  box-sizing: border-box;
  text-decoration: none;
  border: 1px solid var(--student-border);
  border-radius: var(--el-border-radius-base);
  color: var(--student-text);
  background: var(--student-surface);
}
.overview-actions a { padding: 0 12px; gap: 7px; font-size: 14px; font-weight: 550; }
.overview-actions a:hover, .task-stat-link:hover { background: var(--student-hover); }
.overview-actions .primary-link { background: var(--student-accent); color: var(--workbench-on-accent); border-color: var(--student-accent); }
.overview-actions .primary-link:hover { background: var(--student-accent-hover); }
.overview-content { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(290px, 1fr); align-items: stretch; gap: var(--portal-gap); }
.overview-panel { padding: clamp(16px, 2vw, 24px); min-width: 0; border: 1px solid var(--student-border); border-radius: var(--portal-radius); box-shadow: var(--portal-shadow); background: var(--student-surface); }
.panel-heading h3 { font-size: 16px; margin: 0; }
.panel-heading h3 span { margin-left: 3px; color: var(--student-muted); font-size: 13px; font-weight: 500; }
.panel-heading .el-select { width: 100px; }
.trend-frame { margin: 24px 0 18px; height: clamp(234px, 33vh, 360px); }
.task-panel { display: flex; flex-direction: column; }
@media (min-width: 1081px) {
  /* 长任务列表在本栏内滚动，拖动或键盘调序都保留表头和保存入口。 */
  .task-panel .published-list { flex: 1 1 0; height: 0; overflow-y: auto; padding-right: 6px; align-content: start; overscroll-behavior: contain; }
}
.trend-chart { width: 100%; height: 100%; }
.panel-link, .published-main a { gap: 6px; width: fit-content; color: var(--student-accent); font-size: 14px; font-weight: 600; text-decoration: none; }
.panel-link:hover, .published-main a:hover { text-decoration: underline; }
.overview-empty { display: grid; align-content: center; justify-items: center; min-height: 170px; height: 100%; color: var(--student-muted); text-align: center; }
.overview-empty > .el-icon { font-size: 26px; }
.overview-empty p { margin: 8px; font-size: 14px; }
.published-list { display: grid; margin: 12px 0 0; padding: 0; list-style: none; }
.published-list li { display: flex; align-items: center; gap: 9px; padding: 11px 0; min-width: 0; }
.published-list li + li { border-top: 1px solid var(--student-border); }
.published-list li.dragging { opacity: .5; }
.task-handle { cursor: grab; color: var(--student-muted); }
.published-main { display: grid; flex: 1; min-width: 0; gap: 4px; }
.published-main a { color: var(--student-text); font-size: 14px; overflow-wrap: anywhere; }
.published-main span { color: var(--student-muted); font-size: 12px; }
.task-stat-link, .order-buttons button { display: grid; place-items: center; width: 30px; height: 30px; min-height: 0; }
.task-stat-link { color: var(--student-accent); border: 0; }
.order-buttons { display: flex; gap: 2px; }
.order-buttons button { border: 0; background: transparent; color: var(--student-muted); cursor: pointer; border-radius: 5px; }
.order-buttons button:disabled { opacity: .35; cursor: default; }
.order-buttons button:not(:disabled):hover { background: var(--student-hover); }
@media (max-width: 1080px) {
  .overview-content { grid-template-columns: 1fr; }
}
@media (max-width: 680px) {
  .overview-heading { flex-wrap: wrap; }
  .published-list li { gap: 6px; }
  .overview-panel { padding: 14px; }
}
</style>
