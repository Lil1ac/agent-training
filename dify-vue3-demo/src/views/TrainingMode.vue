<!--
  演练模式选择页：从侧边栏进入某任务后，在此选择「标准演练」或「自由实验」再进入对应工作台。
  路由：/training/:taskId/mode
-->
<template>
  <div class="mode-page">
    <div class="workbench-header-bar">
      <div class="header-left">
        <el-button text class="back-btn" @click="router.push('/task-management')">
          <el-icon><ArrowLeft /></el-icon>
          返回任务列表
        </el-button>
      </div>

      <div class="header-right">
        <el-tag type="primary" effect="plain">实训系统</el-tag>
        <el-tag type="info" effect="plain">{{ task?.name || taskIdTag }}</el-tag>
      </div>
    </div>

    <!-- 本任务基本信息（老师配置） -->
    <div class="task-info-card glass-panel">
      <h3 class="task-info-card__title">本任务说明</h3>
      <div v-if="!task && !taskId" class="task-info-card__empty">请从实训首页选择任务进入</div>
      <div v-else-if="!task" class="task-info-card__loading">
        <el-icon class="is-loading"><Loading /></el-icon>
        <span>加载任务信息...</span>
      </div>
      <div v-else class="task-info-card__body">
        <div class="task-info-row">
          <span class="task-info-label">任务名称</span>
          <span class="task-info-value">{{ task.name || '-' }}</span>
        </div>
        <div v-if="task.description" class="task-info-row task-info-row--desc">
          <span class="task-info-label">任务描述</span>
          <p class="task-info-value task-info-desc">{{ task.description }}</p>
        </div>
        <div class="task-info-row task-info-row--meta">
          <span class="task-info-label">难度</span>
          <span class="task-info-value">{{ difficultyLabel(task.difficulty) }}</span>
        </div>
        <div class="task-info-row task-info-row--meta">
          <span class="task-info-label">任务类型</span>
          <span class="task-info-value">{{ task.taskType || '-' }}</span>
        </div>
      </div>
    </div>

    <div class="mode-content">
      <h3 class="mode-section-title">选择演练模式</h3>
      <div class="mode-grid">
        <div
          class="mode-card glass-panel hoverable mode-standard"
          role="button"
          tabindex="0"
          @click="goStandard"
          @keydown.enter="goStandard"
          @keydown.space.prevent="goStandard"
        >
          <div class="card-head">
            <div class="mode-icon standard">
              <el-icon><Compass /></el-icon>
            </div>
            <div class="card-meta">
              <div class="card-title-row">
                <h3>标准演练</h3>
                <el-tag type="warning" effect="plain" size="small">推荐</el-tag>
              </div>
              <p class="card-sub">按步骤协议强引导，适合跟练与考核</p>
            </div>
          </div>

          <ul class="feature-list">
            <li><el-icon><CircleCheckFilled /></el-icon> 按“步骤协议”校验每一步完成情况</li>
            <li><el-icon><CircleCheckFilled /></el-icon> 运行只调用老师发布态 App，结果可追溯</li>
            <li><el-icon><CircleCheckFilled /></el-icon> 适合课堂实训、规范化训练与评分</li>
          </ul>

          <div class="card-actions">
            <el-button type="primary" :icon="ArrowRight" @click.stop="goStandard">进入标准演练</el-button>
          </div>
        </div>

        <div
          class="mode-card glass-panel hoverable mode-experiment"
          role="button"
          tabindex="0"
          @click="goExperiment"
          @keydown.enter="goExperiment"
          @keydown.space.prevent="goExperiment"
        >
          <div class="card-head">
            <div class="mode-icon experiment">
              <el-icon><MagicStick /></el-icon>
            </div>
            <div class="card-meta">
              <div class="card-title-row">
                <h3>自由实验</h3>
                <el-tag type="success" effect="plain" size="small">开放</el-tag>
              </div>
              <p class="card-sub">完整创作空间，适合探索与自定义扩展</p>
            </div>
          </div>

          <ul class="feature-list">
            <li><el-icon><CircleCheckFilled /></el-icon> 学生专属 App：独立草稿、互不干扰</li>
            <li><el-icon><CircleCheckFilled /></el-icon> 运行前自动同步草稿，再执行最新版本</li>
            <li><el-icon><CircleCheckFilled /></el-icon> 适合创新实验、自由探索与拓展任务</li>
          </ul>

          <div class="card-actions">
            <el-button :icon="ArrowRight" @click.stop="goExperiment">进入自由实验</el-button>
          </div>
        </div>
      </div>

      <div class="mode-tip glass-panel">
        <div class="tip-title">
          <el-icon><InfoFilled /></el-icon>
          如何选择
        </div>
        <div class="tip-grid">
          <div class="tip-item">
            <div class="tip-k">需要按规范一步步完成？</div>
            <div class="tip-v">选“标准演练”，系统会按协议校验并引导你完成。</div>
          </div>
          <div class="tip-item">
            <div class="tip-k">想自由尝试不同方案？</div>
            <div class="tip-v">选“自由实验”，你会拥有完整的编排与调试空间。</div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, ArrowRight, CircleCheckFilled, Compass, InfoFilled, Loading, MagicStick } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'

const route = useRoute()
const router = useRouter()

// 当前任务 ID，从路由响应式读取（侧边栏切换任务时组件复用，必须用 computed 才能拿到最新 taskId）
const taskId = computed(() => (route.params.taskId as string) || '')
// 当前任务详情（预留：可用于展示任务名称等）
const task = ref<Task | null>(null)

// 根据任务 ID 拉取任务详情
async function loadTask(id: string) {
  if (!id) {
    task.value = null
    return
  }
  try {
    task.value = await taskApi.getTaskById(id)
  } catch {
    task.value = null
  }
}

onMounted(() => loadTask(taskId.value))
watch(taskId, (id) => loadTask(id), { immediate: false })

// 顶部展示用的任务 ID 截断（最多 12 字符）
const taskIdTag = computed(() => {
  const text = String(taskId.value || '')
  return text.length <= 12 ? text : text.slice(0, 12) + '…'
})

function difficultyLabel(d: string | undefined) {
  if (!d) return '-'
  const s = String(d).toLowerCase()
  if (s === 'easy') return '基础'
  if (s === 'medium') return '进阶'
  if (s === 'hard') return '高阶'
  return d
}

// 进入标准演练工作台
function goStandard() {
  router.push({ name: 'training-standard', params: { taskId: taskId.value } })
}

// 进入自由实验工作台
function goExperiment() {
  router.push({ name: 'training-experiment', params: { taskId: taskId.value } })
}
</script>

<style scoped>
.mode-page {
  position: relative;
  height: 100%;
  padding: 18px;
  box-sizing: border-box;
  overflow: hidden;
  background-color: #f8fafc;
}

.mode-page::before {
  content: "";
  position: absolute;
  inset: -40px;
  z-index: 0;
  background:
    radial-gradient(900px 600px at 12% 10%, rgba(59, 130, 246, 0.12), transparent 55%),
    radial-gradient(900px 600px at 90% 18%, rgba(139, 92, 246, 0.10), transparent 55%);
  pointer-events: none;
}

.workbench-header-bar {
  position: relative;
  z-index: 1;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 255, 255, 0.65);
  border-radius: 14px;
  padding: 12px 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.header-left {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  min-width: 0;
}

.back-btn {
  margin-top: 2px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.task-info-card {
  position: relative;
  z-index: 1;
  margin-top: 16px;
  padding: 16px 20px;
}

.task-info-card__title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 700;
  color: #0f172a;
}

.task-info-card__empty,
.task-info-card__loading {
  font-size: 13px;
  color: #64748b;
  display: flex;
  align-items: center;
  gap: 8px;
}

.task-info-card__body {
  display: grid;
  gap: 10px;
}

.task-info-row {
  display: grid;
  grid-template-columns: 90px 1fr;
  gap: 12px;
  align-items: start;
  font-size: 13px;
}

.task-info-row--meta {
  align-items: center;
}

.task-info-row--desc .task-info-value {
  margin: 0;
}

.task-info-label {
  color: #64748b;
  flex-shrink: 0;
}

.task-info-value {
  color: #0f172a;
  font-weight: 500;
}

.task-info-desc {
  white-space: pre-wrap;
  line-height: 1.5;
}

.mode-section-title {
  margin: 14px 0 10px;
  font-size: var(--section-title-font-size);
  font-weight: 700;
  color: var(--section-title-color);
  position: relative;
  z-index: 1;
}

.mode-content {
  position: relative;
  z-index: 1;
  margin-top: 0;
  display: grid;
  gap: 14px;
}

.hoverable {
  cursor: pointer;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.hoverable:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.08);
}

.mode-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.mode-card {
  position: relative;
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow: hidden;
  animation: card-in 360ms ease both;
}

.mode-card:focus-visible {
  outline: none;
  transform: translateY(-2px);
  box-shadow:
    0 10px 30px rgba(15, 23, 42, 0.12),
    0 0 0 2px rgba(59, 130, 246, 0.22);
}

.mode-card::before {
  content: "";
  position: absolute;
  inset: -1px;
  border-radius: 14px;
  padding: 1px;
  background: linear-gradient(135deg, rgba(59, 130, 246, 0.25), rgba(139, 92, 246, 0.20), rgba(255, 255, 255, 0));
  -webkit-mask:
    linear-gradient(#000 0 0) content-box,
    linear-gradient(#000 0 0);
  -webkit-mask-composite: xor;
  mask-composite: exclude;
  pointer-events: none;
}

.mode-card.mode-experiment::before {
  background: linear-gradient(135deg, rgba(34, 197, 94, 0.22), rgba(59, 130, 246, 0.16), rgba(255, 255, 255, 0));
}

.card-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.mode-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  color: #0b1220;
  background: rgba(255, 255, 255, 0.65);
  border: 1px solid rgba(255, 255, 255, 0.7);
  box-shadow: 0 10px 26px rgba(15, 23, 42, 0.08);
}

.mode-icon.standard {
  background: radial-gradient(circle at 30% 30%, rgba(59, 130, 246, 0.35), rgba(255, 255, 255, 0.62));
}

.mode-icon.experiment {
  background: radial-gradient(circle at 30% 30%, rgba(34, 197, 94, 0.28), rgba(255, 255, 255, 0.62));
}

.card-meta {
  min-width: 0;
  flex: 1;
}

.card-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mode-card h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 800;
  color: #0f172a;
  letter-spacing: 0.2px;
}

.card-sub {
  margin: 6px 0 0;
  font-size: 13px;
  color: #475569;
  line-height: 1.5;
}

.feature-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 10px;
}

.feature-list li {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  color: #334155;
  font-size: 13px;
  line-height: 1.55;
}

.feature-list li :deep(.el-icon) {
  margin-top: 2px;
  color: #22c55e;
}

.card-actions {
  display: flex;
  justify-content: flex-start;
  gap: 10px;
  margin-top: 2px;
}

.mode-tip {
  padding: 14px 16px;
}

.tip-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 800;
  color: #0f172a;
}

.tip-grid {
  margin-top: 10px;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.tip-item {
  padding: 12px 12px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.55);
  border: 1px solid rgba(255, 255, 255, 0.65);
}

.tip-k {
  font-size: 13px;
  font-weight: 800;
  color: #0f172a;
}

.tip-v {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.55;
  color: #475569;
}

@keyframes card-in {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (max-width: 980px) {
  .mode-grid {
    grid-template-columns: 1fr;
  }

  .tip-grid {
    grid-template-columns: 1fr;
  }

  .mode-page {
    padding: 14px;
  }
}
</style>
