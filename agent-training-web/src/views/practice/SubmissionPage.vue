<template>
  <section class="oj report" v-loading="loading">
    <div class="oj-heading">
      <router-link class="oj-link" :to="{ name: 'learning-dashboard', query: { tab: 'history' } }">
        <el-icon><ArrowLeft /></el-icon>
        提交记录
      </router-link>
      <button v-if="attempt" class="oj-link" @click="refresh">
        <el-icon><Refresh /></el-icon>
        刷新结果
      </button>
    </div>
    <el-alert v-if="failed" title="暂时无法读取这次提交" type="warning" :closable="false">
      <button class="oj-link" @click="refresh">重试</button>
    </el-alert>
    <div v-if="report && attempt" class="oj-grid report-grid">
      <div class="oj-paper oj-pad report-summary">
        <div class="oj-between">
          <h2><span class="oj-id">{{ attempt.code }}</span> {{ attempt.title }}</h2>
          <small>{{ when(attempt.submittedAt) }}</small>
        </div>
        <div class="oj-between report-score" role="status">
          <h1 class="oj-status" :class="'is-' + attempt.status">
            <strong v-if="attempt.score != null">{{ attempt.score }} 分</strong>
            <span>{{ verdict[attempt.status] }}</span>
          </h1>
          <span>{{ attempt.passed }} / {{ attempt.total }} 个用例通过</span>
        </div>
        <div class="oj-bars" aria-hidden="true"><i v-for="r in report.cases" :key="r.index" :class="'is-' + r.status" /></div>
        <p v-if="running(attempt.status)" class="oj-note">结果会自动更新，离开页面不影响评测。</p>
        <p v-else-if="attempt.status === 'ERROR'" class="oj-note">
          部分评测证据无法确认，本次暂不计分。请联系教师核对。
        </p>
        <p v-else-if="!current" class="oj-note">这是历史版本的提交，仅供回看。</p>
        <div v-if="compare" class="oj-output">
          上次 {{ compare.attempt.score ?? '未结算' }}　→　本次 {{ attempt.score ?? '未结算' }}
          <details v-if="changeList.length" class="oj-diff" open>
            <summary>{{ changeList.length }} 处配置或连线变化</summary>
            <div v-for="(row, idx) in changeList" :key="idx" class="oj-gap">
              <b>{{ row.title }}</b>
              <div class="oj-old">上次　{{ row.before }}</div>
              <div>本次　{{ row.after }}</div>
            </div>
          </details>
          <p v-else>节点配置与连线相同</p>
          <router-link class="oj-link" :to="reportRoute(compare.attempt.runId)">查看上次提交</router-link>
        </div>
      </div>
      <aside class="oj-paper oj-pad report-actions">
        <div class="oj-between">
          <h3>作答画布</h3>
          <small>{{ attempt.source === 'blank' ? '自主搭建' : '初始画布' }} · {{ nodes(report).length }} 个节点</small>
        </div>
        <router-link v-if="current" class="oj-button primary" :to="solveRoute(attempt.taskId, attempt.source)">
          继续作答
        </router-link>
        <button class="oj-button" v-if="report.previousId" @click="toggle">
          {{ compare ? '收起对比' : '对比上次' }}
        </button>
        <router-link
          class="oj-link"
          :to="{ name: 'learning-execution-trace', query: { traceId: attempt.runId } }"
        >
          查看提交前运行轨迹
        </router-link>
        <router-link v-if="task?.practice" class="oj-link" :to="problemRoute(attempt.taskId)">
          查看当前题面与题解
        </router-link>
        <button class="oj-link restore" v-if="current" @click="restore">恢复此版画布</button>
      </aside>
      <section class="oj-paper report-cases" aria-label="用例结果">
        <details
          v-for="c in report.cases"
          :key="c.index"
          :open="!!c.sample && c.status === 'FAILED'"
          class="oj-case"
        >
          <summary>
            <span :class="'oj-status is-' + c.status">{{ verdict[c.status] }}</span>
            <b>{{ c.sample?.name || '隐藏用例 ' + (c.index + 1) }}</b>
            <small>权重 {{ c.weight }}</small>
            <small v-if="compare">上次 {{ verdict[compare.cases[c.index]?.status] }}</small>
          </summary>
          <div v-if="compare && c.sample && compare.cases[c.index]?.sample" class="oj-compare">
            <small>上次　{{ billing(compare.cases[c.index]) }}</small>
            <small>本次　{{ billing(c) }}</small>
            <details v-if="compare.cases[c.index].output != null">
              <summary>上次输出</summary>
              <div class="oj-output">{{ compare.cases[c.index].output }}</div>
            </details>
          </div>
          <OutcomeDetail
            :item="c"
            :graph="processGraphData(report.graph)"
            :can-focus="current"
            @focus="locate($event, c.index)"
          >
            <router-link
              v-if="current"
              class="oj-link"
              :to="solveRoute(attempt.taskId, attempt.source, { sample: String(c.index) })"
            >
              用当前草稿调试
              <el-icon><Right /></el-icon>
            </router-link>
          </OutcomeDetail>
        </details>
      </section>
    </div>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, onScopeDispose, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Refresh, Right } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { Task } from '@/types/Task'
import type { PracticeReport } from '@/types/Practice'
import api from '@/api/practiceApi'
import taskApi from '@/api/taskApi'
import { processGraphData } from '@/utils/workflowSerializer'
import { problemRoute, solveRoute, running, verdict, when, reportRoute } from './practice'
import { draftKey, getDraft, putDraft } from './drafts'
import OutcomeDetail from './OutcomeDetail.vue'
import { changes, tokenText } from './practiceReview'
import './practice.css'
const route = useRoute(),
  router = useRouter()
const report = ref<PracticeReport>(),
  compare = ref<PracticeReport>(),
  task = ref<Task>()
const attempt = computed(() => report.value?.attempt)
const current = computed(
  () => !!task.value?.practice && task.value?.publishedVersionId === attempt.value?.versionId
)
const loading = ref(true),
  failed = ref(false)
const nodes = (r: PracticeReport) => processGraphData(r.graph)?.nodes || []
const changeList = computed(() =>
  !compare.value || !report.value
    ? []
    : changes(processGraphData(compare.value.graph) || {}, processGraphData(report.value.graph) || {})
)
function locate(id: string, index: number) {
  const a = attempt.value
  if (a && current.value) void router.push(solveRoute(a.taskId, a.source, { sample: String(index), focus: id }))
}
function billing(c: PracticeReport['cases'][number]) {
  const u = c?.sample && c.usage
  if (!u) return '无用量记录'
  return [
    u.steps + ' 步',
    u.millis + ' ms',
    '模型 ' + u.models + ' 次',
    '工具 ' + u.tools + ' 次',
    tokenText(u)
  ].join(' · ')
}
let timer: ReturnType<typeof setTimeout> | undefined
let ctrl: AbortController | undefined
async function refresh() {
  clearTimeout(timer)
  ctrl?.abort()
  ctrl = new AbortController()
  const signal = ctrl.signal
  failed.value = false
  const id = String(route.params.runId)
  try {
    const row = await api.report(id, signal)
    if (signal.aborted) return
    report.value = row
    if (!task.value) {
      const tasks = await taskApi.getAllTasks({ forceRefresh: true })
      if (signal.aborted) return
      const active = tasks.find((t) => t.id === row.attempt.taskId && t.practiceCode)
      if (active) {
        const detail = await taskApi.getTaskById(active.id)
        if (!signal.aborted) task.value = detail
      }
    }
    if (!signal.aborted && running(row.attempt.status)) timer = setTimeout(refresh, 2600)
  } catch {
    if (!signal.aborted) failed.value = true
  } finally {
    if (!signal.aborted) loading.value = false
  }
}
async function toggle() {
  if (compare.value) {
    compare.value = undefined
    return
  }
  const id = report.value?.previousId
  if (!id) return
  try {
    const previous = await api.report(id)
    if (report.value?.previousId === id) compare.value = previous
  } catch {
    ElMessage.error('无法读取上次提交')
  }
}
async function restore() {
  const row = report.value
  if (!row || !current.value) return
  const graph = processGraphData(row.graph)
  if (!graph) return
  const a = row.attempt
  const key = draftKey(a.userId, a.taskId, a.versionId, a.source)
  const cache = getDraft(key)
  try {
    const remote = await api.workspace(a.taskId, a.versionId, a.source)
    if (report.value?.attempt.runId !== row.attempt.runId) return
    if (cache && cache.pending !== false && remote.revision && cache.revision !== remote.revision) {
      ElMessage.warning('本机笔记或草稿尚未同步，请先回到画布选择保留的版本')
      return
    }
    const note = cache && cache.pending !== false ? cache.note : remote.note
    await ElMessageBox.confirm('将替换同一起点的画布，保留笔记和全部提交记录。', '恢复此版画布', {
      type: 'warning'
    })
    if (report.value?.attempt.runId !== row.attempt.runId) return
    const restored = {
      nodes: graph.nodes || [],
      edges: graph.edges || [],
      ...graph,
      flowVersion: 'training.flow/1'
    }
    const result = await api.saveWorkspace(a.taskId, a.source, {
      versionId: a.versionId,
      graph: restored,
      note,
      revision: remote.revision
    })
    putDraft(key, restored, note, result.revision, false)
  } catch (e) {
    if (e instanceof Error) ElMessage.warning(e.message)
    return
  }
  await router.push(solveRoute(a.taskId, a.source))
}
watch(
  () => route.params.runId,
  () => {
    loading.value = true
    report.value = undefined
    compare.value = undefined
    task.value = undefined
    void refresh()
  },
  { immediate: true }
)
onScopeDispose(() => {
  clearTimeout(timer)
  ctrl?.abort()
})
</script>
<style scoped>
.report { container-type: inline-size; }
.report-grid {
  grid-template-areas: "summary actions" "cases actions";
  grid-template-columns: minmax(0, 1fr) clamp(275px, 27%, 310px);
  gap: var(--portal-gap);
}
.report-summary { grid-area: summary; }
.report-summary .oj-id { margin-right: 10px; font-weight: 400; }
.report-score { margin-top: 14px; font-size: 13px; color: var(--student-muted); }
.report-score .oj-status {
  display: flex;
  align-items: baseline;
  gap: 14px;
  font-size: 16px;
}
.report-score strong { font-size: 26px; color: var(--student-text); }
.report-summary .oj-bars { height: 6px; margin-bottom: 0; }
.report-summary .oj-note, .report-summary > .oj-output { margin-top: 12px; }
.report-cases { grid-area: cases; }
.report-actions {
  grid-area: actions;
  display: grid;
  gap: 10px;
  font-size: 13px;
}
.report-actions .oj-link { min-height: 28px; font-weight: 500; }
.report-actions .oj-link.restore {
  border-top: 1px solid var(--portal-line);
  padding-top: 10px;
  color: var(--portal-secondary);
}
@media (min-height: 490px) {
  .report-actions { position: sticky; top: 16px; }
}
@container (max-width: 790px) {
  .report-grid {
    grid-template-areas: "summary" "actions" "cases";
    grid-template-columns: minmax(0, 1fr);
  }
  .report-actions {
    position: static;
    display: flex;
    flex-wrap: wrap;
    gap: 8px 16px;
  }
  .report-actions .oj-between { width: 100%; }
  .report-actions .oj-link.restore { border: 0; padding-top: 0; }
  .report-actions .oj-link { min-height: 34px; }
  .report-cases .oj-case { padding: 13px 14px; }
}
.oj-diff {
  margin: 12px 0;
  max-height: 360px;
  overflow: auto;
  overscroll-behavior: contain;
}
.oj-diff > div {
  padding: 10px 0;
  border-bottom: 1px solid var(--portal-line);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.oj-compare {
  display: grid;
  gap: 6px;
  margin-bottom: 14px;
  padding: 10px;
  background: var(--practice-soft);
  border-radius: 6px;
}
.oj-old {
  color: var(--student-muted);
}

.oj-case {
  padding: 15px 21px;
}
.oj-case + .oj-case {
  border-top: 1px solid var(--portal-line);
}
.oj-case > summary > * {
  margin-inline-start: 8px;
}
.oj-case[open] > summary {
  margin-bottom: 14px;
}
.oj .oj-bars i.is-PASSED {
  background: var(--practice-accent);
}
.oj .oj-bars i.is-FAILED {
  background: var(--status-fail-color);
}
</style>
