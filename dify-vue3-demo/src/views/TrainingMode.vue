<!--
  演练模式选择页：从侧边栏进入某任务后，在此选择「标准演练」或「自由实验」再进入对应工作台。
  路由：/training/:taskId/mode
-->
<template>
  <div class="mode-page">
    <!-- 顶栏：返回 + 当前任务 -->
    <header class="mode-header">
      <div class="mode-header__inner">
        <el-button
          text
          class="mode-back"
          aria-label="返回任务列表"
          @click="router.push({ name: 'learning-dashboard' })"
        >
          <el-icon class="mode-back__icon"><ArrowLeft /></el-icon>
          <span>返回任务列表</span>
        </el-button>
        <div class="mode-header__meta">
          <span class="mode-header__badge mode-header__badge--system">实训系统</span>
          <span v-if="task || taskId" class="mode-header__badge mode-header__badge--task">
            {{ task?.name || taskIdTag }}
          </span>
        </div>
      </div>
    </header>

    <main class="mode-main">
      <!-- 当前任务摘要（加载中/无任务时占位） -->
      <section v-if="task || taskId || loadingTask" class="task-summary" aria-label="当前任务信息">
        <div v-if="!task && !taskId" class="task-summary__empty">
          请从实训首页选择任务进入
        </div>
        <div v-else-if="loadingTask" class="task-summary__loading">
          <el-icon class="is-loading"><Loading /></el-icon>
          <span>加载任务信息...</span>
        </div>
        <div v-else-if="task" class="task-summary__body">
          <div class="task-summary__row">
            <span class="task-summary__label">任务</span>
            <span class="task-summary__name">{{ task.name || '—' }}</span>
          </div>
          <div class="task-summary__row">
            <span class="task-summary__label">难度</span>
            <span class="task-summary__difficulty" :class="'task-summary__difficulty--' + difficultyClass(task.difficulty)">
              {{ difficultyLabel(task.difficulty) }}
            </span>
          </div>
          <div v-if="task.taskType" class="task-summary__row">
            <span class="task-summary__label">类型</span>
            <span class="task-summary__value">{{ task.taskType }}</span>
          </div>
          <div v-if="task.description" class="task-summary__row task-summary__row--desc">
            <span class="task-summary__label">任务描述</span>
            <div class="task-summary__desc markdown-body" v-html="descriptionHtml" />
          </div>
        </div>
      </section>

      <!-- 主标题与说明 -->
      <section class="mode-hero" aria-labelledby="mode-title">
        <h1 id="mode-title" class="mode-hero__title">选择演练模式</h1>
        <p class="mode-hero__subtitle">
          根据你的学习目标选择一种方式，开始本任务的实训。两种模式可随时切换。
        </p>
      </section>

      <!-- 模式卡片 -->
      <section class="mode-cards" aria-label="演练模式选项">
        <article
          class="mode-card mode-card--standard"
          :class="{ 'mode-card--disabled': !canGo }"
          role="button"
          tabindex="0"
          aria-labelledby="mode-standard-title"
          @click="canGo && goStandard()"
          @keydown.enter.prevent="canGo && goStandard()"
          @keydown.space.prevent="canGo && goStandard()"
        >
          <div class="mode-card__accent mode-card__accent--standard" aria-hidden="true" />
          <div class="mode-card__head">
            <div class="mode-card__icon mode-card__icon--standard" aria-hidden="true">
              <el-icon><Compass /></el-icon>
            </div>
            <div class="mode-card__meta">
              <div class="mode-card__title-row">
                <h2 id="mode-standard-title" class="mode-card__title">标准演练</h2>
                <span class="mode-card__tag mode-card__tag--recommend">推荐</span>
              </div>
              <p class="mode-card__subtitle">按步骤协议强引导，适合跟练与考核</p>
            </div>
          </div>
          <ul class="mode-card__features" role="list">
            <li>按「步骤协议」校验每一步完成情况</li>
            <li>运行只调用老师发布态 App，结果可追溯</li>
            <li>适合课堂实训、规范化训练与评分</li>
          </ul>
          <p class="mode-card__scene">适用场景：首次学习、随堂练习、达标考核</p>
          <div class="mode-card__actions">
            <el-button type="primary" :icon="ArrowRight" :disabled="!canGo" @click.stop="canGo && goStandard()">
              进入标准演练
            </el-button>
          </div>
        </article>

        <article
          class="mode-card mode-card--experiment"
          :class="{ 'mode-card--disabled': !canGo }"
          role="button"
          tabindex="0"
          aria-labelledby="mode-experiment-title"
          @click="canGo && goExperiment()"
          @keydown.enter.prevent="canGo && goExperiment()"
          @keydown.space.prevent="canGo && goExperiment()"
        >
          <div class="mode-card__accent mode-card__accent--experiment" aria-hidden="true" />
          <div class="mode-card__head">
            <div class="mode-card__icon mode-card__icon--experiment" aria-hidden="true">
              <el-icon><MagicStick /></el-icon>
            </div>
            <div class="mode-card__meta">
              <div class="mode-card__title-row">
                <h2 id="mode-experiment-title" class="mode-card__title">自由实验</h2>
                <span class="mode-card__tag mode-card__tag--open">开放</span>
              </div>
              <p class="mode-card__subtitle">完整创作空间，适合探索与自定义扩展</p>
            </div>
          </div>
          <ul class="mode-card__features" role="list">
            <li>学生专属 App：独立草稿、互不干扰</li>
            <li>运行前自动同步草稿，再执行最新版本</li>
            <li>适合创新实验、自由探索与拓展任务</li>
          </ul>
          <p class="mode-card__scene">适用场景：二次创作、参数调优、自主探究</p>
          <div class="mode-card__actions">
            <el-button :icon="ArrowRight" :disabled="!canGo" @click.stop="canGo && goExperiment()">
              进入自由实验
            </el-button>
          </div>
        </article>
      </section>

      <!-- 如何选择 -->
      <section class="mode-faq" aria-labelledby="faq-title">
        <h2 id="faq-title" class="mode-faq__title">
          <el-icon class="mode-faq__icon"><InfoFilled /></el-icon>
          如何选择
        </h2>
        <div class="mode-faq__grid">
          <div class="mode-faq__item">
            <h3 class="mode-faq__q">需要按规范一步步完成？</h3>
            <p class="mode-faq__a">选「标准演练」，系统会按协议校验并引导你完成每一步，适合跟练与考核。</p>
          </div>
          <div class="mode-faq__item">
            <h3 class="mode-faq__q">想自由尝试不同方案？</h3>
            <p class="mode-faq__a">选「自由实验」，你将拥有完整的编排与调试空间，可修改节点、参数并反复运行。</p>
          </div>
        </div>
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, ArrowRight, Compass, InfoFilled, Loading, MagicStick } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import { getDifficultyLabel, getDifficultyClass } from '@/constants/studyPlan'
import { renderMarkdown } from '@/utils/markdown'

const route = useRoute()
const router = useRouter()

const taskId = computed(() => (route.params.taskId as string) || '')
const task = ref<Task | null>(null)
const loadingTask = ref(false)

async function loadTask(id: string) {
  if (!id) {
    task.value = null
    return
  }
  loadingTask.value = true
  try {
    task.value = await taskApi.getTaskById(id)
  } catch {
    task.value = null
  } finally {
    loadingTask.value = false
  }
}

onMounted(() => loadTask(taskId.value))
watch(taskId, (id) => loadTask(id), { immediate: false })

const taskIdTag = computed(() => {
  const text = String(taskId.value || '')
  return text.length <= 12 ? text : text.slice(0, 12) + '…'
})

const canGo = computed(() => !!taskId.value)

const descriptionHtml = computed(() => {
  const desc = task.value?.description
  if (!desc || typeof desc !== 'string') return ''
  return renderMarkdown(desc.trim())
})

function difficultyLabel(d: string | undefined) {
  return getDifficultyLabel(d)
}

function difficultyClass(d: string | undefined) {
  return getDifficultyClass(d)
}

function goStandard() {
  if (!canGo.value) return
  router.push({ name: 'learning-training-standard', params: { taskId: taskId.value } })
}

function goExperiment() {
  if (!canGo.value) return
  router.push({ name: 'learning-training-experiment', params: { taskId: taskId.value } })
}
</script>

<style scoped>
.mode-page {
  min-height: 100%;
  height: 100%;
  padding: 20px 24px 32px;
  box-sizing: border-box;
  background: var(--panel-bg);
  position: relative;
  overflow-x: hidden;
  overflow-y: auto;
}

.mode-page::before {
  content: "";
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  background:
    radial-gradient(ellipse 80% 50% at 50% -20%, rgba(14, 165, 233, 0.08), transparent 50%),
    radial-gradient(ellipse 60% 40% at 100% 50%, rgba(34, 197, 94, 0.06), transparent 45%);
}

/* ----- 顶栏 ----- */
.mode-header {
  position: relative;
  z-index: 1;
  margin-bottom: 24px;
}

.mode-header__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 16px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.mode-back {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  font-size: 14px;
  color: var(--panel-text);
  cursor: pointer;
  transition: color 0.2s ease;
}

.mode-back:hover {
  color: var(--panel-accent);
}

.mode-back:focus-visible {
  outline: 2px solid var(--panel-accent);
  outline-offset: 2px;
  border-radius: 4px;
}

.mode-back__icon {
  font-size: 16px;
}

.mode-header__meta {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mode-header__badge {
  font-size: 12px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.mode-header__badge--system {
  background: rgba(14, 165, 233, 0.1);
  color: #0369a1;
}

.mode-header__badge--task {
  background: var(--panel-hover);
  color: var(--panel-text);
}

/* ----- 任务摘要 ----- */
.task-summary {
  position: relative;
  z-index: 1;
  margin-bottom: 28px;
  padding: 14px 18px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  font-size: 13px;
}

.task-summary__empty,
.task-summary__loading {
  color: var(--panel-muted);
  display: flex;
  align-items: center;
  gap: 8px;
}

.task-summary__body {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 12px 20px;
}

.task-summary__row {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.task-summary__row--desc {
  width: 100%;
  flex-direction: column;
  gap: 4px;
}

.task-summary__label {
  color: var(--panel-muted);
  flex-shrink: 0;
}

.task-summary__name {
  font-weight: 600;
  color: var(--panel-text);
}

.task-summary__value {
  color: var(--panel-text);
}

.task-summary__difficulty {
  font-weight: 600;
  font-size: 13px;
  padding: 2px 8px;
  border-radius: 4px;
}

.task-summary__difficulty--easy {
  background: rgba(34, 197, 94, 0.12);
  color: #15803d;
}

.task-summary__difficulty--medium {
  background: rgba(245, 158, 11, 0.12);
  color: #b45309;
}

.task-summary__difficulty--hard {
  background: rgba(239, 68, 68, 0.12);
  color: #b91c1c;
}

.task-summary__desc {
  margin: 0;
  width: 100%;
  color: var(--panel-text);
  line-height: 1.6;
}

.task-summary__desc :deep(p) { margin: 0 0 0.5em; }
.task-summary__desc :deep(p:last-child) { margin-bottom: 0; }
.task-summary__desc :deep(h1),
.task-summary__desc :deep(h2),
.task-summary__desc :deep(h3) {
  margin: 0.75em 0 0.35em;
  font-weight: 600;
  color: var(--panel-text);
}
.task-summary__desc :deep(h1:first-child),
.task-summary__desc :deep(h2:first-child),
.task-summary__desc :deep(h3:first-child) { margin-top: 0; }
.task-summary__desc :deep(ul),
.task-summary__desc :deep(ol) { margin: 0.5em 0; padding-left: 1.5em; }
.task-summary__desc :deep(li) { margin-bottom: 0.25em; }
.task-summary__desc :deep(pre),
.task-summary__desc :deep(code) {
  background: var(--markdown-code-bg, #f1f5f9);
  border-radius: var(--markdown-code-radius, 4px);
  font-family: ui-monospace, monospace;
}
.task-summary__desc :deep(pre) { padding: 10px; overflow-x: auto; margin: 0.5em 0; }
.task-summary__desc :deep(code) { padding: 2px 6px; font-size: 0.92em; }
.task-summary__desc :deep(a) { color: var(--panel-accent); }
.task-summary__desc :deep(blockquote) { margin: 0.5em 0; padding-left: 1em; border-left: 3px solid var(--panel-border); color: var(--panel-muted); }

/* ----- Hero ----- */
.mode-hero {
  position: relative;
  z-index: 1;
  margin-bottom: 28px;
}

.mode-hero__title {
  margin: 0 0 8px;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--panel-text);
}

.mode-hero__subtitle {
  margin: 0;
  font-size: 14px;
  line-height: 1.5;
  color: var(--panel-muted);
  max-width: 520px;
}

/* ----- 模式卡片 ----- */
.mode-cards {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-bottom: 32px;
}

.mode-card {
  position: relative;
  padding: 22px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  cursor: pointer;
  transition: box-shadow 0.2s ease, border-color 0.2s ease, background-color 0.2s ease;
  overflow: hidden;
  animation: mode-card-in 0.35s ease both;
}

.mode-card:nth-child(1) { animation-delay: 0.05s; }
.mode-card:nth-child(2) { animation-delay: 0.1s; }

.mode-card:hover:not(.mode-card--disabled) {
  border-color: #bae6fd;
  box-shadow: 0 8px 24px rgba(14, 165, 233, 0.12);
}

.mode-card--experiment:hover:not(.mode-card--disabled) {
  border-color: #bbf7d0;
  box-shadow: 0 8px 24px rgba(34, 197, 94, 0.12);
}

.mode-card:focus-visible {
  outline: none;
  border-color: var(--panel-accent);
  box-shadow: 0 0 0 2px rgba(14, 165, 233, 0.25);
}

.mode-card--disabled {
  cursor: not-allowed;
  opacity: 0.85;
}

.mode-card__accent {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
}

.mode-card__accent--standard {
  background: linear-gradient(90deg, #0ea5e9, #38bdf8);
}

.mode-card__accent--experiment {
  background: linear-gradient(90deg, #22c55e, #4ade80);
}

.mode-card__head {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  margin-bottom: 16px;
}

.mode-card__icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  font-size: 22px;
}

.mode-card__icon--standard {
  background: rgba(14, 165, 233, 0.12);
  color: #0369a1;
}

.mode-card__icon--experiment {
  background: rgba(34, 197, 94, 0.12);
  color: #15803d;
}

.mode-card__meta {
  min-width: 0;
  flex: 1;
}

.mode-card__title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.mode-card__title {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: var(--panel-text);
  letter-spacing: -0.01em;
}

.mode-card__tag {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 4px;
}

.mode-card__tag--recommend {
  background: rgba(245, 158, 11, 0.15);
  color: #b45309;
}

.mode-card__tag--open {
  background: rgba(34, 197, 94, 0.15);
  color: #15803d;
}

.mode-card__subtitle {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.45;
  color: var(--panel-muted);
}

.mode-card__features {
  margin: 0 0 12px;
  padding: 0;
  list-style: none;
}

.mode-card__features li {
  position: relative;
  padding-left: 18px;
  margin-bottom: 8px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--panel-text);
}

.mode-card__features li::before {
  content: "";
  position: absolute;
  left: 0;
  top: 8px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--panel-accent);
}

.mode-card--experiment .mode-card__features li::before {
  background: #22c55e;
}

.mode-card__scene {
  margin: 0 0 16px;
  font-size: 12px;
  color: var(--panel-muted);
  padding: 8px 10px;
  background: var(--panel-hover);
  border-radius: 6px;
}

.mode-card__actions {
  margin-top: auto;
  padding-top: 4px;
}

/* ----- FAQ ----- */
.mode-faq {
  position: relative;
  z-index: 1;
  padding: 18px 20px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
}

.mode-faq__title {
  margin: 0 0 14px;
  font-size: 14px;
  font-weight: 700;
  color: var(--panel-text);
  display: flex;
  align-items: center;
  gap: 8px;
}

.mode-faq__icon {
  font-size: 16px;
  color: var(--panel-accent);
}

.mode-faq__grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.mode-faq__item {
  padding: 12px 14px;
  background: var(--panel-hover);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius-sm);
}

.mode-faq__q {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--panel-text);
}

.mode-faq__a {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--panel-muted);
}

@keyframes mode-card-in {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (max-width: 900px) {
  .mode-page {
    padding: 16px 18px 24px;
  }

  .mode-cards {
    grid-template-columns: 1fr;
    gap: 16px;
    margin-bottom: 24px;
  }

  .mode-card:nth-child(2) {
    animation-delay: 0.08s;
  }

  .mode-faq__grid {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .mode-card {
    animation: none;
  }
}
</style>
