<template>
  <section class="oj problem-view" v-loading="loading">
    <div class="oj-between problem-back">
      <router-link class="oj-link" :to="{ name: 'learning-dashboard' }">
        <el-icon><ArrowLeft /></el-icon>
        返回题库
      </router-link>
      <span v-if="paper && stats" class="oj-note">
        {{ stats.best == null ? '暂无成绩' : '最高 ' + stats.best + ' 分' }} · 已提交 {{ stats.attempts }} 次
        <router-link class="oj-link" :to="reportRoute(stats.latest.runId)">最近提交</router-link>
      </span>
    </div>
    <el-result
      v-if="!loading && !paper"
      icon="warning"
      title="当前题目不可用"
      sub-title="请检查题目是否已发布或稍后重试"
    >
      <template #extra><button class="oj-button" @click="load">重新加载</button></template>
    </el-result>
    <div v-if="paper && task" class="oj-grid problem-layout">
      <header class="problem-title">
        <h1>{{ task.name }}</h1>
        <p>
          <span class="oj-id">{{ paper.settings.code }}</span>
          <span v-if="task.difficulty">{{ task.difficulty }}</span>
          <span v-if="task.tags?.length">{{ task.tags.join(' · ') }}</span>
        </p>
      </header>
      <aside class="oj-paper oj-pad problem-start">
        <div class="oj-between">
          <h3>选择起点</h3>
          <router-link class="oj-link" :to="{name:'learning-problem-lab',params:{taskId:id},query:{node:'template-transform'}}">进入节点实验</router-link>
        </div>
        <div v-for="s in starts" :key="s.id" class="oj-stack">
          <button class="oj-button" :class="{ primary: s.id === 'starter' }" @click="start(s.id)">
            {{ hasDraft(s.id) ? '继续' : '' }}{{ s.name }}
            <el-icon><Right /></el-icon>
          </button>
          <small>{{ s.help }}</small>
        </div>
        <p class="oj-note">画布和笔记分别保存，评分规则相同。</p>
      </aside>
      <section class="oj-paper oj-pad problem-content">
        <nav class="oj-nav oj-tabs" aria-label="题目内容">
          <button v-for="item in tabs" :key="item" :class="{ selected: tab === item }"
            :aria-pressed="tab === item" @click="tab = item">
            {{ item }}
          </button>
        </nav>
        <ProblemStatement v-if="tab === '题目描述'" :task="task" @try="start('starter', String($event.index))" />
        <template v-else-if="tab === '提交记录'">
          <PracticeHistory :items="history" :versions="versions" />
          <el-pagination
            v-if="total > 20"
            layout="prev, pager, next"
            :current-page="page"
            :page-size="20"
            :pager-count="5"
            :total="total"
            @current-change="records"
          />
        </template>
        <section v-else class="oj-prose">
          <router-link v-if="paper.settings.solutionGraph" class="oj-button primary"
            :to="{name:'learning-problem-lab',params:{taskId:id},query:{mode:'solution'}}">打开可编辑题解</router-link>
          <div
            v-if="paper.settings.solution"
            class="markdown-body"
            v-html="renderMarkdown(paper.settings.solution)"
          />
          <el-empty v-else-if="!paper.settings.solutionGraph" :image-size="70" description="发布者尚未提供公开题解" />
        </section>
      </section>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, ref, watch, onScopeDispose } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ArrowLeft, Right } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import taskApi from '@/api/taskApi'
import api from '@/api/practiceApi'
import type { Task } from '@/types/Task'
import type { PracticeAttempt, PracticeProgress, StartFrom } from '@/types/Practice'
import { renderMarkdown } from '@/utils/markdown'
import { getDraft, draftKey } from './drafts'
import { reportRoute, solveRoute } from './practice'
import PracticeHistory from './PracticeHistory.vue'
import ProblemStatement from './ProblemStatement.vue'
import './practice.css'

const { user } = useAuth()
const route = useRoute(),
  router = useRouter()
const id = computed(() => String(route.params.taskId))
const tab = ref('题目描述'),
  tabs = ['题目描述', '提交记录', '题解']
const starts = [
  { id: 'starter', name: '初始画布', help: '修改老师提供的流程。' },
  { id: 'blank', name: '自主搭建', help: '从用户输入节点开始搭建。' }
] as const
const task = ref<Task>(),
  stats = ref<PracticeProgress>()
const history = ref<PracticeAttempt[]>([]),
  total = ref(0),
  page = ref(1),
  loading = ref(true)
const paper = computed(() => task.value?.practice)
const versions = computed(() => new Map([[id.value, task.value?.publishedVersionId]]))
const cloud = ref(new Set<StartFrom>())
const hasDraft = (source: StartFrom) =>
  cloud.value.has(source) ||
  !!getDraft(draftKey(user.value?.id || '', id.value, task.value?.publishedVersionId || '', source))
function start(source: StartFrom, sample?: string) {
  void router.push(solveRoute(id.value, source, sample == null ? {} : { sample }))
}
let ctrl: AbortController | undefined
async function records(n: number) {
  const signal = ctrl?.signal
  const result = await api.history(n, id.value, 20, signal)
  if (!signal?.aborted) {
    history.value = result.items
    total.value = result.total
    page.value = n
  }
}
async function load() {
  ctrl?.abort()
  ctrl = new AbortController()
  const signal = ctrl.signal
  loading.value = true
  task.value = undefined
  cloud.value = new Set()
  tab.value = '题目描述'
  try {
    const [row, list] = await Promise.all([taskApi.getTaskById(id.value), api.progress(signal), records(1)])
    if (signal.aborted) return
    task.value = row
    if (row.publishedVersionId)
      for (const start of starts) {
        void api
          .workspace(id.value, row.publishedVersionId, start.id, signal)
          .then((draft) => {
            if (!signal.aborted && draft.revision) cloud.value.add(start.id)
          })
          .catch(() => {})
      }
    stats.value = list.find((r) => r.latest.versionId === row.publishedVersionId)
  } catch {
    if (!signal.aborted) task.value = undefined
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
watch(id, load, { immediate: true })
onScopeDispose(() => ctrl?.abort())
</script>
<style scoped>
.problem-view { container-type: inline-size; }
.problem-back { margin-bottom: 14px; }
.problem-back .oj-note .oj-link { margin-left: 10px; }
.problem-layout {
  grid-template-areas: "title title" "content start";
  grid-template-columns: minmax(0, 1fr) clamp(254px, 26%, 300px);
  gap: var(--portal-gap);
}
.problem-title { grid-area: title; overflow-wrap: anywhere; }
.problem-title h1 { font-size: var(--portal-title-size); font-weight: 650; letter-spacing: 0; }
.problem-title p {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 16px;
  margin-top: 6px;
  color: var(--student-muted);
  font-size: 13px;
}
.problem-content { grid-area: content; }
.problem-start {
  grid-area: start;
  display: grid;
  gap: 16px;
}
.problem-start .oj-link { font-size: 13px; }
.problem-start p { border-top: 1px solid var(--portal-line); padding-top: 12px; }
.oj-tabs {
  border-bottom: 1px solid var(--student-border);
  margin-bottom: 20px;
}
@media (min-height: 530px) {
  .problem-start { position: sticky; top: 16px; }
}
/* 题面很长，窄屏也要能在首屏找到两个作答入口。 */
@container (max-width: 820px) {
  .problem-layout {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas: "title" "start" "content";
  }
  .problem-start {
    position: static;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
    padding: 14px;
  }
  .problem-start .oj-between, .problem-start p { grid-column: 1 / -1; }
  .problem-start .oj-button { padding-inline: 4px; gap: 4px; }
  .problem-start small { font-size: 12px; }
  .problem-start p { padding-top: 8px; }
}
</style>
