<template>
  <el-drawer
    :model-value="true"
    :title="task.name + ' · 提交统计'"
    size="min(94vw,880px)"
    append-to-body
    @closed="emit('close')"
  >
    <div class="oj oj-gap statistics" v-loading="loading">
      <div class="oj-between">
        <el-select v-model="version" aria-label="题目版本" style="width: min(300px, 100%)">
          <el-option
            v-for="v in versions"
            :key="v"
            :value="v"
            :label="(task.versionId === v ? '最近发布' : '历史版本') + ' · ' + v.slice(0, 8)"
          />
        </el-select>
        <div class="oj-actions">
          <button class="oj-button" @click="load" :disabled="loading">
            <el-icon><Refresh /></el-icon>
            刷新
          </button>
          <button class="oj-button" :disabled="loading || !rows.length" @click="download">
            <el-icon><Download /></el-icon>
            导出 CSV
          </button>
        </div>
      </div>
      <p v-if="failed" role="alert">提交加载失败，请刷新重试。</p>
      <template v-else>
        <dl class="summary">
          <div v-for="stat in stats" :key="stat[0]">
            <dt>{{ stat[0] }}</dt>
            <dd>{{ stat[1] }}</dd>
          </div>
        </dl>
        <p class="oj-note">
          平均分按每位提交者在本版的最高分计算，排队、评测中和异常记录除外。
        </p>
        <div class="oj-between">
          <div class="oj-toggle">
            <button
              v-for="tab in tabs"
              :key="tab"
              :class="{ active: activeTab === tab }"
              :aria-pressed="activeTab === tab"
              @click="activeTab = tab"
            >
              {{ tab }}
            </button>
          </div>
          <el-input
            v-if="!byCase"
            v-model="keyword"
            aria-label="搜索提交者"
            placeholder="搜索用户名或用户 ID"
            :prefix-icon="Search"
            clearable
            style="width: min(220px, 100%)"
          />
        </div>
        <section v-if="byCase" class="oj-paper">
          <p class="oj-note oj-pad">按已结算的提交计算，同一人多次提交分别计入。</p>
          <p v-if="!loading && !cases.length" class="oj-pad">本版本暂无已结算的提交。</p>
          <div v-for="test in cases" :key="test.index" class="case-stat">
            <div class="oj-flex">
              <small>{{ test.sample ? '公开' : '隐藏' }} · {{ test.index + 1 }}</small>
              <b>{{ test.name }}</b>
              <small>权重 {{ test.weight }}</small>
            </div>
            <progress :value="test.passed" :max="test.attempts" :aria-label="test.name + ' 通过率'" />
            <span>{{ test.passed }} / {{ test.attempts }}</span>
            <strong>{{ Math.round((test.passed * 100) / test.attempts) }}%</strong>
          </div>
        </section>
        <section v-else class="oj-paper">
          <p v-if="!loading && !view.length" class="oj-pad">
            {{ rows.length ? '没有匹配的提交者。' : '本版本暂无提交。' }}
          </p>
          <template v-else>
            <div class="result muted">
              <span>提交者</span>
              <span>{{ showAll ? '通过用例' : '提交次数' }}</span>
              <span>{{ showAll ? '得分' : '最高分' }}</span>
              <span>{{ showAll ? '状态' : '最近一次' }}</span>
              <span></span>
            </div>
            <button class="result item" v-for="r in pageRows" :key="r.latest.runId" @click="open(r.latest)">
              <span class="oj-flex">
                <b>{{ student(r.latest.userId) }}</b>
                <small>{{ when(r.latest.submittedAt) }}</small>
              </span>
              <span>{{ showAll ? r.latest.passed + ' / ' + r.latest.total : r.attempts }}</span>
              <strong>{{ r.best ?? '—' }}</strong>
              <span :class="'oj-status is-' + r.latest.status">{{ verdict[r.latest.status] }}</span>
              <el-icon><ArrowRight /></el-icon>
            </button>
          </template>
        </section>
        <el-pagination
          v-if="!byCase && view.length > 20"
          v-model:current-page="page"
          :page-size="20"
          :total="view.length"
          layout="prev, pager, next"
          :pager-count="5"
          small
        />
      </template>
    </div>
    <SubmissionDetailDrawer
      v-model="detail"
      v-model:submitted-run-id="runId"
      initial-tab="evaluation"
      practice
      :task-name="task.name"
      :student-name="currentName"
      @closed="load"
    />
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ArrowRight, Refresh, Download, Search } from '@element-plus/icons-vue'
import userApi from '@/api/userApi'
import api from '@/api/practiceApi'
import type { PracticeAttempt, PracticeDraft, PracticeCaseStats } from '@/types/Practice'
import SubmissionDetailDrawer from '@/views/teacher/SubmissionDetailDrawer.vue'
import { csvCell, groupScores, verdict, when } from './practice'

const props = defineProps<{ task: PracticeDraft }>()
const emit = defineEmits<{ close: [] }>()
const version = ref(props.task.versionId ?? '')
const tabs = ['按提交者', '每次提交', '用例通过率'] as const
const activeTab = ref<(typeof tabs)[number]>('按提交者')
const showAll = computed(() => activeTab.value === '每次提交')
const byCase = computed(() => activeTab.value === '用例通过率')
const caseStats = ref<PracticeCaseStats[]>([])
const cases = computed(() => caseStats.value.filter((test) => test.versionId === version.value))
const keyword = ref('')
const attempts = ref<PracticeAttempt[]>([])
const names = ref(new Map<string, string>())
const loading = ref(false)
const failed = ref(false)
const detail = ref(false)
const currentName = ref('')
const runId = ref('')
const page = ref(1)
const versions = computed(() =>
  Array.from(
    new Set([...(props.task.versionId ? [props.task.versionId] : []), ...attempts.value.map((t) => t.versionId)])
  )
)
const rows = computed(() => attempts.value.filter((t) => t.versionId === version.value))
const groups = computed(() => groupScores(rows.value))
const scores = computed(() => groups.value.map((g) => g.best).filter((n): n is number => n != null))
const stats = computed(() => [
  ['提交者', groups.value.length],
  ['通过人数', scores.value.filter((s) => s === 100).length],
  [
    '平均最高分',
    scores.value.length ? Math.round(scores.value.reduce((a, b) => a + b, 0) / scores.value.length) : '—'
  ],
  ['总提交', rows.value.length]
])
const student = (id: string) => names.value.get(id) || id.slice(0, 8)
const view = computed(() =>
  (showAll.value
    ? rows.value.map((latest) => ({ latest, attempts: 1, best: latest.score }))
    : groups.value
  ).filter(({ latest }) =>
    (student(latest.userId) + ' ' + latest.userId).toLowerCase().includes(keyword.value.trim().toLowerCase())
  )
)
const pageRows = computed(() => view.value.slice((page.value - 1) * 20, page.value * 20))
watch([activeTab, version, keyword], () => {
  page.value = 1
})
let request: AbortController | undefined
function open(row: PracticeAttempt) {
  currentName.value = student(row.userId)
  runId.value = row.runId
  detail.value = true
}
async function load() {
  request?.abort()
  const controller = new AbortController()
  request = controller
  failed.value = false
  loading.value = true
  try {
    const data: PracticeAttempt[] = []
    const breakdown = await api.caseStats(props.task.id, controller.signal)
    for (let index = 1; !controller.signal.aborted; index++) {
      const result = await api.teacher(props.task.id, index, controller.signal)
      data.push(...result.items)
      if (!result.items.length || data.length >= result.total) break
    }
    if (controller.signal.aborted) return
    // 评测期间可能插入新记录，按运行 ID 去除跨页重复项。
    caseStats.value = breakdown
    attempts.value = Array.from(new Map(data.map((t) => [t.runId, t])).values())
    if (!version.value) version.value = versions.value[0] ?? ''
    page.value = Math.min(page.value, Math.max(1, Math.ceil(view.value.length / 20)))
    if (!data.length) return
    try {
      const wanted = new Set(data.map((t) => t.userId).filter((id) => !names.value.has(id)))
      let seen = 0
      for (let index = 1; wanted.size && !controller.signal.aborted; index++) {
        const result = await userApi.listVisibleUsers({ page: index, size: 100 })
        if (controller.signal.aborted) break
        for (const user of result.items) if (wanted.delete(user.id)) names.value.set(user.id, user.username)
        seen += result.items.length
        if (!result.items.length || seen >= result.total) break
      }
    } catch {
      /* 名册不可读时显示用户 ID，统计仍使用真实提交。 */
    }
  } catch {
    if (!controller.signal.aborted) {
      failed.value = true
      attempts.value = []
      caseStats.value = []
    }
  } finally {
    if (!controller.signal.aborted) loading.value = false
  }
}
function download() {
  const data = [
    [
      '题号',
      '题目',
      '版本',
      '用户 ID',
      '提交者',
      '提交时间',
      '状态',
      '得分',
      '通过用例',
      '用例数',
      '作答起点',
      '运行 ID'
    ],
    ...rows.value.map((r) => [
      r.code,
      r.title,
      r.versionId,
      r.userId,
      student(r.userId),
      r.submittedAt,
      verdict[r.status],
      r.score,
      r.passed,
      r.total,
      r.source === 'starter' ? '起始图' : '空白画布',
      r.runId
    ])
  ]
  const content = data.map((row) => row.map(csvCell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob(['\uFEFF' + content], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = (rows.value[0]?.code ?? '练习') + '-' + version.value.slice(0, 8) + '-提交记录.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
onMounted(load)
onBeforeUnmount(() => request?.abort())
</script>

<style scoped>
.summary {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin: 0;
  padding: 14px 0;
  border-block: 1px solid var(--portal-line);
}
.summary > div {
  padding-inline: 16px;
}
.summary > div + div { border-left: 1px solid var(--portal-line); }
.summary dt { color: var(--student-muted); font-size: 13px; }
.summary dd {
  margin: 2px 0 0;
  font-size: 21px;
  font-weight: 600;
  overflow-wrap: anywhere;
}
.statistics .result {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 86px 72px 88px 18px;
  align-items: center;
  gap: 8px;
  text-align: right;
  padding: 12px 16px;
  width: 100%;
}
.statistics .result > span:first-child {
  text-align: left;
}
.statistics .item {
  border-top: 1px solid var(--portal-line);
}
@media (hover: hover) {
  .statistics .item:hover { background: var(--practice-paper); }
}
.case-stat {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(90px, 23%) 92px 58px;
  align-items: center;
  gap: 12px;
  padding: 13px 16px;
  border-top: 1px solid var(--portal-line);
  text-align: right;
  font-variant-numeric: tabular-nums;
}
.case-stat > div {
  text-align: left;
  overflow-wrap: anywhere;
}
.case-stat progress {
  appearance: none;
  width: 100%;
  height: 8px;
  border: 0;
  border-radius: 6px;
  overflow: hidden;
  background: var(--practice-soft);
  accent-color: var(--practice-accent);
}
.case-stat progress::-webkit-progress-bar {
  background: var(--practice-soft);
}
.case-stat progress::-webkit-progress-value {
  background: var(--practice-accent);
  border-radius: 6px;
}
@media (max-width: 650px) {
  .case-stat {
    grid-template-columns: minmax(0, 1fr) 82px 54px;
  }
  .case-stat progress {
    display: none;
  }
  .summary {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    row-gap: 12px;
  }
  .summary > div:nth-child(odd) { border-left: none; }
  .statistics .result {
    grid-template-columns: minmax(0, 1fr) 50px 46px 62px;
    gap: 5px;
    padding: 10px;
  }
  .result > :last-child {
    display: none;
  }
}
</style>
