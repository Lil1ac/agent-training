<template>
  <div class="dashboard-container">
    <div class="dashboard-header">
      <h1 class="greeting">您好, {{ user?.username || 'Student' }}</h1>
      <p class="sub-greeting">您已完成基础 Agent 开发环境配置，可以开始构建您的智能体应用</p>
    </div>

    <div class="dashboard-layout">
      <!-- 左侧/主要面板 -->
      <div class="main-panel">
        <!-- 统计卡片 -->
        <div class="stats-row">
          <div class="stat-card">
            <div class="stat-content">
              <div class="stat-number">{{ ongoingCount }}</div>
              <div class="stat-label">运行中 Agent</div>
            </div>
            <div class="stat-icon icon-ongoing">
              <el-icon><Timer /></el-icon>
            </div>
          </div>
          <div class="stat-card">
            <div class="stat-content">
              <div class="stat-number">{{ completedCount }}</div>
              <div class="stat-label">已发布应用</div>
            </div>
            <div class="stat-icon icon-completed">
              <el-icon><Check /></el-icon>
            </div>
          </div>
          <div class="stat-card">
            <div class="stat-content">
              <div class="stat-number">{{ achievementCount }}</div>
              <div class="stat-label">获得勋章</div>
            </div>
            <div class="stat-icon icon-achievement">
              <el-icon><Trophy /></el-icon>
            </div>
          </div>
        </div>

        <!-- 图表与列表 -->
        <div class="charts-section">
          <!-- 饼图 -->
          <div class="chart-card pie-card">
            <h3 class="card-title">实训进度分布</h3>
            <div class="chart-wrapper">
               <v-chart class="echart" :option="pieOption" autoresize />
            </div>
            <div class="chart-legend">
              <span class="legend-item"><span class="dot pending"></span> 待开始</span>
              <span class="legend-item"><span class="dot ongoing"></span> 开发中</span>
              <span class="legend-item"><span class="dot completed"></span> 已发布</span>
            </div>
          </div>

          <!-- 任务列表 -->
          <div class="chart-card list-card">
            <h3 class="card-title">推荐实训任务</h3>
            <div class="task-list">
              <el-empty v-if="activeTasks.length === 0" description="暂无进行中的任务" :image-size="60" />
              <div v-for="task in activeTasks" :key="task.id" class="task-item" @click="enterTraining(task)">
                <div class="task-icon">
                  <el-icon><Monitor /></el-icon>
                </div>
                <div class="task-info">
                  <div class="task-name-row">
                    <span class="task-name">{{ task.name }}</span>
                    <span class="task-status">完成度: {{ task.progress || 0 }}%</span>
                  </div>
                  <el-progress 
                    :percentage="task.progress || 0" 
                    :color="getProgressColor(task)"
                    :show-text="false"
                    class="task-progress"
                  />
                </div>
                <div class="task-percentage">{{ task.progress || 0 }}%</div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧面板 -->
      <div class="right-panel">
        <!-- 雷达图 -->
        <div class="chart-card radar-card">
          <h3 class="card-title">Agent 能力评估 (接口待开发)</h3>
          <div class="radar-wrapper">
             <!-- 缺失 API 的占位符 -->
             <el-empty description="暂无能力评估数据" :image-size="80" />
             <!-- <v-chart class="echart" :option="radarOption" autoresize /> -->
          </div>
        </div>

        <!-- 最近活动 -->
        <div class="chart-card recent-card">
          <h3 class="card-title">最近构建记录 (接口待开发)</h3>
          <div class="timeline">
             <el-empty description="暂无最近活动" :image-size="60" />
             <!-- 
             <div v-for="(item, index) in recentActivities" :key="index" class="timeline-item">
               <div class="timeline-marker"></div>
               <div class="timeline-content">
                 <div class="timeline-title">{{ item.title }}</div>
                 <div class="timeline-time">{{ item.time }}</div>
                 <div class="timeline-progress">
                    <el-progress :percentage="100" status="success" :show-text="true" />
                 </div>
               </div>
             </div>
             -->
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { Timer, Check, Trophy, Monitor } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import studentWorkflowApi from '@/api/studentWorkflowApi'
import useAuth from '@/composables/useAuth'
import type { Task, StudentWorkflow } from '@/api/types'
import { ElMessage } from 'element-plus'

// ECharts 设置
import { use } from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";
import { PieChart, RadarChart } from "echarts/charts";
import {
  TitleComponent,
  TooltipComponent,
  LegendComponent,
  GridComponent
} from "echarts/components";
import VChart from "vue-echarts";

use([
  CanvasRenderer,
  PieChart,
  RadarChart,
  TitleComponent,
  TooltipComponent,
  LegendComponent,
  GridComponent
]);

const { user } = useAuth()
const router = useRouter()
const tasks = ref<Task[]>([])
const workflows = ref<StudentWorkflow[]>([])

// 计算统计数据
const ongoingCount = computed(() => workflows.value.length) // 假设存在即意味着正在进行/已完成
const completedCount = computed(() => workflows.value.filter(w => w.status === 'completed').length)
const achievementCount = ref(0) // 暂无 API

// 活跃任务逻辑
const activeTasks = computed(() => {
  return workflows.value.map(w => {
    const t = tasks.value.find(task => task.id === w.taskId)
    if (!t) return null
    
    // 解析标准步骤协议以获取总数（steps 字段已废弃）
    let stepCount = 0
    try {
      const protocol: any = (t as any).standardStepProtocol
      const raw = typeof protocol === 'string' ? JSON.parse(protocol) : protocol
      const steps = raw?.steps
      if (Array.isArray(steps)) stepCount = steps.length
    } catch (e) {
      stepCount = 0
    }

    return {
      ...t,
      stepCount,
      status: w.status || 'ongoing',
      // 我们没有细粒度的进度，所以依赖状态
      isCompleted: w.status === 'completed' || w.status === 'success',
      progress: (w.status === 'completed' || w.status === 'success') ? 100 : 0
    }
  }).filter(t => t !== null)
})

const pieOption = ref({})
// const radarOption = ref({}) // 禁用直到 API 存在

onMounted(async () => {
  await fetchData()
  initCharts()
})

const fetchData = async () => {
  try {
    const tasksRes = await taskApi.getAllTasks()
    tasks.value = tasksRes || []

    // 获取学生工作流 (进度)
    if (user.value?.id) {
      workflows.value = await studentWorkflowApi.getAllWorkflows(user.value.id)
    } else {
      workflows.value = []
    }
    
  } catch (error) {
    console.error('获取看板数据失败', error)
    ElMessage.error('无法加载看板数据')
  }
}

const getProgressColor = (task: any) => {
  const p = task.progress || 0
  if (p === 100) return '#00B578'
  if (p > 0) return '#FF9900'
  return '#E0E0E0'
}

const enterTraining = (task: Task) => {
  router.push({
    name: 'training-mode',
    params: { taskId: task.id }
  })
}

const initCharts = () => {
  // Pie Chart
  const total = tasks.value.length
  const ongoing = ongoingCount.value
  const completed = completedCount.value

  pieOption.value = {
    tooltip: {
      trigger: 'item'
    },
    series: [
      {
        name: '实验进度',
        type: 'pie',
        radius: ['50%', '70%'],
        avoidLabelOverlap: false,
        label: {
          show: true,
          position: 'center',
          formatter: `总计\n${total}`,
          fontSize: 20,
          fontWeight: 'bold',
          color: '#333'
        },
        emphasis: {
          label: {
            show: true,
            fontSize: 22,
            fontWeight: 'bold'
          }
        },
        labelLine: {
          show: false
        },
        data: [
          { value: ongoing - completed, name: '开发中', itemStyle: { color: '#FF9900' } },
          { value: completed, name: '已发布', itemStyle: { color: '#00B578' } },
          { value: Math.max(0, total - ongoing), name: '待开始', itemStyle: { color: '#F0F2F5' } }
        ]
      }
    ]
  }
}
</script>

<style scoped>
.dashboard-container {
  max-width: 1400px;
  margin: 0 auto;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
}

.dashboard-header {
  margin-bottom: 24px;
}

.greeting {
  font-size: 24px;
  font-weight: 700;
  color: #1a1a1a;
  margin-bottom: 8px;
}

.sub-greeting {
  font-size: 14px;
  color: #666;
}

.dashboard-layout {
  display: flex;
  gap: 24px;
}

.main-panel {
  flex: 2;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.right-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-width: 300px;
}

/* Stats Cards */
.stats-row {
  display: flex;
  gap: 20px;
}

.stat-card {
  flex: 1;
  background: #fff;
  border-radius: 16px;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.03);
  transition: transform 0.2s;
}

.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.06);
}

.stat-content {
  display: flex;
  flex-direction: column;
}

.stat-number {
  font-size: 32px;
  font-weight: 700;
  color: #1a1a1a;
  line-height: 1.2;
}

.stat-label {
  font-size: 13px;
  color: #666;
  margin-top: 4px;
}

.stat-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
}

.icon-ongoing {
  background-color: #FFF7E6;
  color: #FF9900;
}

.icon-completed {
  background-color: #E6FFFB;
  color: #00B578;
}

.icon-achievement {
  background-color: #F9F0FF;
  color: #722ED1;
}

/* Charts Section */
.charts-section {
  display: flex;
  gap: 24px;
}

.chart-card {
  background: #fff;
  border-radius: 16px;
  padding: 24px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.03);
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: #1a1a1a;
  margin-bottom: 20px;
}

.pie-card {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.chart-wrapper {
  width: 100%;
  height: 250px;
}

.echart {
  width: 100%;
  height: 100%;
}

.chart-legend {
  display: flex;
  gap: 16px;
  margin-top: 10px;
}

.legend-item {
  font-size: 12px;
  color: #666;
  display: flex;
  align-items: center;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 6px;
}

.dot.pending { background-color: #F0F2F5; }
.dot.ongoing { background-color: #FF9900; }
.dot.completed { background-color: #00B578; }

/* List Card */
.list-card {
  flex: 1.5;
}

.task-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.task-item {
  display: flex;
  align-items: center;
  gap: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid #f0f0f0;
  cursor: pointer;
  transition: background-color 0.2s;
}

.task-item:hover {
  background-color: #fafafa;
}

.task-item:last-child {
  border-bottom: none;
}

.task-icon {
  width: 40px;
  height: 40px;
  background-color: #F0F9FF;
  color: #00B578;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.task-info {
  flex: 1;
}

.task-name-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
}

.task-name {
  font-weight: 500;
  font-size: 14px;
  color: #1a1a1a;
}

.task-status {
  font-size: 12px;
  color: #999;
}

.task-meta {
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: #999;
  margin-top: 4px;
}

.task-action {
  color: #ccc;
  font-size: 18px;
}

/* Right Panel Cards */
.radar-card, .recent-card {
  background: #fff;
  border-radius: 16px;
  padding: 24px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.03);
}

.radar-wrapper {
  height: 250px;
}

.timeline {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.timeline-item {
  position: relative;
  padding-left: 20px;
  border-left: 2px solid #f0f0f0;
}

.timeline-marker {
  position: absolute;
  left: -5px;
  top: 0;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: #00B578;
}

.timeline-title {
  font-size: 14px;
  font-weight: 500;
  color: #1a1a1a;
  margin-bottom: 4px;
}

.timeline-time {
  font-size: 12px;
  color: #999;
  margin-bottom: 8px;
}

/* Responsive */
@media (max-width: 1024px) {
  .dashboard-layout {
    flex-direction: column;
  }
  
  .charts-section {
    flex-direction: column;
  }
}
</style>
