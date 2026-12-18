<template>
  <div class="oj practice-hub" v-loading="loading">
    <header class="oj-top">
      <nav class="hub-tabs" aria-label="题库导航">
        <router-link
          v-for="item in tabs"
          :key="item.id"
          :class="{ selected: tab === item.id }"
          :aria-current-value="tab === item.id ? 'page' : 'false'"
          :to="toTab(item.id)"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          {{ item.name }}
        </router-link>
      </nav>
      <div v-if="tab === 'bank' || teacher" class="hub-tools">
        <small v-if="tab === 'bank' && !failed" role="status">共 {{ filtered.length }} 题</small>
        <div v-if="tab === 'bank'" class="oj-toggle oj-views" role="group" aria-label="浏览方式">
          <button
            v-for="choice in views"
            :key="choice.label"
            :class="{ active: view === choice.label }"
            :aria-pressed="view === choice.label"
            @click="view = choice.label"
          >
            <el-icon><component :is="choice.icon" /></el-icon>
            {{ choice.label }}
          </button>
        </div>
        <router-link v-if="teacher" class="oj-link" :to="{ name: 'workspace-practice' }">
          题库管理
          <el-icon><Right /></el-icon>
        </router-link>
      </div>
    </header>
    <el-alert v-if="failed" :closable="false" type="error" title="数据加载失败">
      <button class="oj-link" @click="load">重新加载</button>
    </el-alert>
    <template v-else-if="tab === 'bank'">
      <div class="oj-grid" :class="{ 'alternate-view': view !== '列表' }">
        <section class="oj-paper bank-list" aria-label="题目">
          <div class="oj-filters">
            <div class="bank-search">
              <el-input
                v-model="query"
                :prefix-icon="Search"
                clearable
                placeholder="搜索题号、题目或知识点"
                aria-label="搜索题库"
              />
              <select v-model="level" aria-label="难度">
                <option value="">全部难度</option>
                <option v-for="v in levels" :key="v">{{ v }}</option>
              </select>
              <select v-model="tag" aria-label="知识点">
                <option value="">知识点</option>
                <option v-for="v in tags" :key="v">{{ v }}</option>
              </select>
              <button class="oj-button" :disabled="!filtered.length" @click="random">
                <el-icon><Switch /></el-icon>
                随机一题
              </button>
            </div>
            <div class="oj-toggle" role="group" aria-label="作答状态">
              <button
                v-for="(item, i) in phases"
                :key="item"
                :class="{ active: phase === i }"
                :aria-pressed="phase === i"
                @click="phase = i"
              >
                <el-icon v-if="item === '收藏'"><Star /></el-icon>
                {{ item }}
              </button>
            </div>
          </div>
          <PracticeReading
            v-if="view === '读题' && filtered.length"
            :tasks="filtered"
            :best="best"
            @reload="load"
          />
          <div v-else-if="view === '按能力' && filtered.length" class="oj-subjects">
            <section v-for="group in groups" :key="group.name" class="oj-subject">
              <div class="oj-between">
                <h3>{{ group.name }}</h3>
                <small>{{ group.solved }} / {{ group.tasks.length }} 通过</small>
              </div>
              <router-link v-for="t in group.tasks" :key="t.id" :to="destination(t)">
                <span class="oj-id">{{ t.practiceCode }}</span>
                <strong>{{ t.name }}</strong>
                <small :class="{ full: best(t) === 100 }">
                  {{ best(t) == null ? t.difficulty : best(t) + ' 分' }}
                </small>
              </router-link>
            </section>
          </div>
          <template v-else-if="view === '列表'">
            <div class="oj-question oj-labels">
              <span>状态</span>
              <span>题目</span>
              <button v-for="item in sortOptions" :key="item.key" :class="{ sorted: sort === item.key }"
                :aria-label="item.label + (sort === item.key ? (asc ? '，当前升序' : '，当前降序') : '排序')"
                @click="sortBy(item.key)">
                {{ item.label }}<el-icon><component :is="sort === item.key ? (asc ? Top : Bottom) : Sort" /></el-icon>
              </button>
              <span />
            </div>
            <article v-for="t in filtered" :key="t.id" class="oj-question">
              <span
                class="oj-indicator"
                :class="'p' + state(t)"
                :title="phases[state(t)]"
                :aria-label="phases[state(t)]"
              >
                <el-icon v-if="state(t) === 3"><CircleCheckFilled /></el-icon>
                <el-icon v-else-if="state(t) === 2"><Clock /></el-icon>
                <i v-else />
              </span>
              <router-link class="oj-question-link" :to="destination(t)">
                <span v-if="t.practiceCode" class="oj-id">{{ t.practiceCode }}</span>
                <span class="oj-flex">
                  <b>{{ t.name }}</b>
                  <small>{{ (t.tags?.length ? t.tags : [t.taskType]).filter(Boolean).join(' · ') }}</small>
                </span>
              </router-link>
              <span class="oj-level" :class="'d' + levels.indexOf(t.difficulty || '')">
                <span v-if="levels.includes(t.difficulty || '')" class="difficulty-bars" aria-hidden="true"><i /><i /><i /></span>
                {{ t.difficulty || '—' }}
              </span>
              <span class="oj-best" :class="{ full: best(t) === 100 }">{{ best(t) ?? '—' }}</span>
              <button
                class="oj-save"
                :class="{ saved: stars.has(t.id) }"
                :aria-label="(stars.has(t.id) ? '取消收藏' : '收藏') + t.name"
                :aria-pressed="stars.has(t.id)"
                :disabled="savingStars.has(t.id)"
                @click="collect(t.id)"
              >
                <el-icon>
                  <StarFilled v-if="stars.has(t.id)" />
                  <Star v-else />
                </el-icon>
              </button>
            </article>
          </template>
          <el-empty
            v-if="!loading && !filtered.length"
            :description="!problems.length ? '暂时没有已发布的题目' : '没有符合条件的题目'"
            :image-size="80"
          >
            <button v-if="problems.length" class="oj-button" @click="clear">清除筛选</button>
            <router-link v-else :to="{ name: 'learning-overview' }" class="oj-button">浏览实训任务</router-link>
          </el-empty>
        </section>
        <aside class="oj-rail" v-if="view === '列表'">
          <section v-if="focus" class="oj-paper oj-feature">
            <div class="feature-art">
              <div class="oj-overline">
                <el-icon><Flag /></el-icon>
                {{ state(focus) === 2 ? '继续练习' : state(focus) === 3 ? '重新挑战' : '试试这道题' }}
              </div>
              <svg
                viewBox="0 0 242 115"
                aria-hidden="true"
                class="oj-illustration"
                fill="none"
                stroke="currentColor"
                stroke-width="1.7"
                stroke-linejoin="round"
              >
                <ellipse cx="117" cy="96" rx="85" ry="10" fill="currentColor" opacity=".08" stroke="none" />
                <path d="M36 77 118 57l60 18-78 24z" fill="var(--art-teal)" />
                <path d="M36 76v9l64 22 78-24v-9l-78 23z" fill="var(--student-surface)" />
                <path d="M100 97v10" />
                <path d="M46 62v10l60 21 75-23V60l-75 21z" fill="var(--book-gold)" />
                <path d="M46 62 121 42l60 18-75 22Z" fill="var(--student-surface)" />
                <path d="M60 48v9l54 21 62-20v-9" fill="var(--student-surface)" />
                <path d="M58 48 126 31l52 17-64 20z" fill="var(--art-blue)" />
                <g transform="translate(74 20) rotate(-12)">
                  <rect width="74" height="43" rx="5" fill="var(--student-surface)" />
                  <rect x="9" y="9" width="15" height="11" rx="2" fill="var(--brand-mint)" />
                  <path d="M30 10h33M30 16h21M10 28h52M10 34h33" />
                </g>
                <path d="m169 53 29 26" stroke-width="9" stroke-linecap="round" />
                <circle cx="154" cy="38" r="26" fill="var(--book-gold)" />
                <circle cx="154" cy="38" r="20" fill="var(--student-surface)" />
                <path d="m145 38 7 7 12-15" stroke="var(--practice-accent)" stroke-width="4" stroke-linecap="round" />
                <path d="M42 15l3 9 8 2-8 3-3 8-3-8-8-3 8-2Z" fill="var(--book-gold)" />
                <path d="M197 21h10m-5-5v10M30 48h8m-4-4v8" />
              </svg>
            </div>
            <div class="oj-pad">
              <small>{{ focus.practiceCode }} · {{ focus.difficulty }}</small>
              <h2>{{ focus.name }}</h2>
              <p v-if="last">
                {{
                  running(last.status)
                    ? '上次提交正在评测'
                    : last.status === 'ERROR'
                      ? '上次评测异常'
                      : '上次通过 ' + last.passed + ' / ' + last.total + ' 个用例'
                }}
              </p>
              <p v-else>{{ focus.tags?.join(' · ') }}</p>
              <router-link
                class="oj-button primary"
                :to="
                  last && running(last.status)
                    ? reportRoute(last.runId)
                    : last
                      ? solveRoute(focus.id, last.source)
                      : destination(focus)
                "
              >
                {{ last && running(last.status) ? '查看评测' : last ? '继续作答' : '查看题目' }}
                <el-icon><Right /></el-icon>
              </router-link>
            </div>
          </section>
          <section class="oj-paper oj-pad bank-progress">
            <div class="oj-between">
              <h3>我的进度</h3>
              <router-link class="oj-link" :to="toTab('skills')">查看分析</router-link>
            </div>
            <div class="oj-number">
              {{ solved }}
              <small>/ {{ problems.length }} 题已通过</small>
            </div>
            <div class="oj-bars"><i v-for="t in problems" :key="t.id" :class="'p' + state(t)" /></div>
            <div class="oj-between progress-legend">
              <small>已通过 {{ solved }}</small>
              <small>练习中 {{ started }}</small>
              <small>未开始 {{ problems.length - solved - started }}</small>
            </div>
          </section>
          <router-link class="oj-paper oj-pad workbench-link" :to="{ name: 'learning-overview' }">
            <el-icon><Monitor /></el-icon>
            查看全部实训任务
            <el-icon><ArrowRight /></el-icon>
          </router-link>
        </aside>
      </div>
    </template>
    <template v-else-if="tab === 'history'">
      <div class="oj-heading">
        <h1>
          提交记录
          <small>{{ total }} 次</small>
        </h1>
        <button class="oj-button" @click="load">
          <el-icon><Refresh /></el-icon>
          刷新
        </button>
      </div>
      <section class="oj-paper"><PracticeHistory :items="history" :versions="versions" /></section>
      <el-pagination
        v-if="total > 20"
        layout="prev, pager, next"
        :page-size="20"
        :total="total"
        :current-page="page"
        @current-change="changePage"
      />
    </template>
    <template v-else-if="tab === 'rank'">
      <div class="oj-heading">
        <h1>排行榜</h1>
        <small>只计当前版本的最高分。先按通过题数，再按总分排名，同分并列。</small>
      </div>
      <section class="oj-paper">
        <div class="oj-rank oj-labels">
          <span>名次</span>
          <span>学员</span>
          <span>通过题数</span>
          <span>总分</span>
        </div>
        <div v-for="r in standings" :key="r.alias" class="oj-rank" :class="{ mine: r.mine }">
          <strong>{{ r.rank }}</strong>
          <span>{{ r.mine ? '我' : '学员' }} · {{ r.alias }}</span>
          <span>{{ r.solved }}</span>
          <strong>{{ r.points }}</strong>
        </div>
        <el-empty v-if="!standings.length" description="还没有已结算的提交" :image-size="82" />
      </section>
      <el-pagination
        v-if="total > 30"
        layout="prev, pager, next"
        :page-size="30"
        :total="total"
        :current-page="page"
        @current-change="changePage"
      />
    </template>
    <template v-else>
      <div class="oj-heading">
        <h1>能力分析</h1>
        <small>按知识点统计每题最高分。未作答和未结算的题目不计入均分。</small>
      </div>
      <section class="oj-paper">
        <div v-for="s in skillRows" :key="s.name" class="oj-skill">
          <b>{{ s.name }}</b>
          <span>{{ s.solved }} / {{ s.tasks.length }} 通过</span>
          <div class="oj-meter"><i :style="{ width: (s.average || 0) + '%' }" /></div>
          <strong>{{ s.average == null ? '未尝试' : s.average + ' 分' }}</strong>
          <button class="oj-link" @click="bySkill(s.name)">
            查看题目
            <el-icon><ArrowRight /></el-icon>
          </button>
        </div>
        <el-empty v-if="!skillRows.length" description="暂无已发布的题目" />
      </section>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch, onScopeDispose } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Star,
  StarFilled,
  List,
  Grid,
  Notebook,
  Sort,
  Top,
  Bottom,
  Monitor,
  Reading,
  Trophy,
  DataAnalysis,
  Clock,
  Search,
  Switch,
  CircleCheckFilled,
  Flag,
  Right,
  ArrowRight,
  Refresh
} from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import api from '@/api/practiceApi'
import type { Task } from '@/types/Task'
import type { PracticeAttempt, PracticeProgress, PracticeStanding } from '@/types/Practice'
import useAuth from '@/composables/useAuth'
import PracticeReading from './PracticeReading.vue'
import { problemRoute, solveRoute, reportRoute, skillsFor, running, searchable } from './practice'
import PracticeHistory from './PracticeHistory.vue'
import './practice.css'

const tabs = [
  { id: 'bank', name: '题库', icon: Reading },
  { id: 'history', name: '提交记录', icon: Clock },
  { id: 'rank', name: '排行榜', icon: Trophy },
  { id: 'skills', name: '能力分析', icon: DataAnalysis }
]
const route = useRoute(),
  router = useRouter()
const { user } = useAuth()
const teacher = computed(() => ['admin', 'teacher'].includes(user.value?.role?.toLowerCase() || ''))
const tab = computed(() => tabs.find((t) => t.id === route.query.tab)?.id || 'bank')
const page = computed(() => Math.max(1, parseInt(String(route.query.page)) || 1))
const toTab = (id: string) => ({ name: 'learning-dashboard', query: id === 'bank' ? {} : { tab: id } })
const changePage = (n: number) => router.push({ query: { tab: tab.value, page: n } })
const phases = ['全部', '未开始', '练习中', '已通过', '收藏'],
  levels = ['简单', '中等', '困难']
const tasks = ref<Task[]>([]),
  progress = ref<PracticeProgress[]>([]),
  standings = ref<PracticeStanding[]>([]),
  history = ref<PracticeAttempt[]>([])
const loading = ref(true),
  failed = ref(false),
  total = ref(0),
  query = ref(''),
  level = ref(''),
  tag = ref(''),
  phase = ref(0)
const views = [
  { label: '列表', icon: List },
  { label: '按能力', icon: Grid },
  { label: '读题', icon: Notebook }
]
const view = ref('列表')
const sortOptions = [
  { key: 'difficulty', label: '难度' },
  { key: 'score', label: '最高分' }
]
const sort = ref(''), asc = ref(true)
const key = computed(() => 'practice:stars:' + user.value?.id)
const stars = ref(new Set<string>())
const starVersions = new Map<string, number>()
const savingStars = ref(new Set<string>())
let starLoad: AbortController | undefined
async function loadStars(k: string) {
  starLoad?.abort()
  const ctrl = new AbortController()
  starLoad = ctrl
  starVersions.clear()
  stars.value = new Set()
  if (!user.value?.id) return
  const legacy = new Set<string>()
  try {
    for (const id of JSON.parse(localStorage.getItem(k) || '[]')) if (typeof id === 'string') legacy.add(id)
  } catch {
    /* 旧缓存无法读取时仍可从服务器获取 */
  }
  try {
    const remote = await api.favorites(ctrl.signal)
    if (ctrl.signal.aborted || k !== key.value) return
    for (const row of remote) {
      starVersions.set(row.taskId, row.revision)
      if (row.active) stars.value.add(row.taskId)
    }
    // 仅迁移服务端从未见过的老收藏，不能用另一台设备的缓存复活已取消的收藏。
    for (const id of legacy)
      if (!starVersions.has(id) && !ctrl.signal.aborted && k === key.value) {
        try {
          const row = await api.star(id, true, 0)
          if (ctrl.signal.aborted || k !== key.value) return
          starVersions.set(id, row.revision)
          stars.value.add(id)
        } catch {
          /* 已下架的题目不能重新收藏 */
        }
      }
    if (k === key.value && !ctrl.signal.aborted) cacheStars()
  } catch {
    if (!ctrl.signal.aborted) stars.value = legacy
  }
}
function cacheStars() {
  try {
    localStorage.setItem(key.value, JSON.stringify([...stars.value]))
  } catch {
    /* 服务器已保存 */
  }
}
watch(key, (k) => void loadStars(k), { immediate: true })
onScopeDispose(() => starLoad?.abort())
async function collect(id: string) {
  if (savingStars.value.has(id)) return
  const k = key.value
  savingStars.value.add(id)
  const active = !stars.value.has(id)
  if(active)stars.value.add(id)
  else stars.value.delete(id)
  try {
    const row = await api.star(id, active, starVersions.get(id) || 0)
    if (key.value !== k) return
    starVersions.set(id, row.revision)
    if (row.active) stars.value.add(id)
    else stars.value.delete(id)
    cacheStars()
  } catch (e) {
    if (k === key.value) {
      ElMessage.warning(e instanceof Error ? e.message : '收藏暂时无法同步')
      await loadStars(k)
    }
  } finally {
    savingStars.value.delete(id)
  }
}
const problems = computed(() => tasks.value.filter((t) => t.practiceCode))
const versions = computed(() => new Map(problems.value.map((t) => [t.id, t.publishedVersionId])))
const scores = computed(() => new Map(progress.value.map((r) => [r.latest.versionId, r])))
const stat = (task: Task) => scores.value.get(task.publishedVersionId || '')
const best = (task: Task) => stat(task)?.best
const state = (task: Task) => (best(task) === 100 ? 3 : stat(task) ? 2 : 1)
const solved = computed(() => problems.value.filter((t) => state(t) === 3).length)
const started = computed(() => problems.value.filter((t) => state(t) === 2).length)
const skillRows = computed(() => skillsFor(problems.value, progress.value))
const tags = computed(() => skillRows.value.map((s) => s.name))
const destination = (t: Task) => problemRoute(t.id)
const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  const list = problems.value.filter(
    (t) =>
      (!phase.value || (phase.value === 4 ? stars.value.has(t.id) : state(t) === phase.value)) &&
      (!level.value || t.difficulty === level.value) &&
      (!tag.value || (t.tags?.length ? t.tags : [t.taskType || '综合练习']).includes(tag.value)) &&
      (!q || searchable(t).includes(q))
  )
  const value = (t: Task) => (sort.value === 'score' ? (best(t) ?? -1) : levels.indexOf(t.difficulty || ''))
  return list.sort((a, b) =>
    sort.value
      ? (value(a) - value(b)) * (asc.value ? 1 : -1)
      : a.practiceCode!.localeCompare(b.practiceCode!, 'zh', { numeric: true })
  )
})
const groups = computed(() =>
  skillsFor(filtered.value, progress.value)
    .filter((group) => !tag.value || group.name === tag.value)
    .sort((a, b) => b.tasks.length - a.tasks.length)
)
const focus = computed(
  () =>
    [...filtered.value]
      .filter((t) => state(t) === 2)
      .sort((a, b) => Date.parse(stat(b)!.latest.submittedAt) - Date.parse(stat(a)!.latest.submittedAt))[0] ||
    filtered.value.find((t) => state(t) !== 3) ||
    filtered.value[0]
)
const last = computed(() => focus.value && stat(focus.value)?.latest)
function random() {
  const t = filtered.value[Math.floor(Math.random() * filtered.value.length)]
  if (t) void router.push(destination(t))
}
function sortBy(k: string) {
  asc.value = sort.value === k ? !asc.value : k !== 'score'
  sort.value = k
}
function clear() {
  query.value = ''
  level.value = ''
  tag.value = ''
  phase.value = 0
}
function bySkill(name: string) {
  clear()
  view.value = '列表'
  tag.value = name
  void router.push(toTab('bank'))
}

let request: AbortController | undefined
let timer: ReturnType<typeof setTimeout> | undefined
async function load() {
  request?.abort()
  clearTimeout(timer)
  const ctrl = new AbortController()
  request = ctrl
  failed.value = false
  loading.value = true
  try {
    if (tab.value === 'rank') {
      const result = await api.standings(page.value, ctrl.signal)
      if (!ctrl.signal.aborted) {
        standings.value = result.items
        total.value = result.total
      }
    } else {
      const [list, stats, records] = await Promise.all([
        taskApi.getAllTasks({ forceRefresh: true }),
        api.progress(ctrl.signal),
        tab.value === 'history' ? api.history(page.value, undefined, 20, ctrl.signal) : undefined
      ])
      if (ctrl.signal.aborted) return
      tasks.value = list
      progress.value = stats
      if (records) {
        history.value = records.items
        total.value = records.total
      }
      if ((records?.items || stats.map((s) => s.latest)).some((r) => running(r.status)))
        timer = setTimeout(load, 6000)
    }
  } catch {
    if (!ctrl.signal.aborted) failed.value = true
  } finally {
    if (!ctrl.signal.aborted) loading.value = false
  }
}
watch([tab, page, () => user.value?.id], load, { immediate: true })
onScopeDispose(() => {
  request?.abort()
  clearTimeout(timer)
})
</script>

<style scoped>
.practice-hub {
  container-type: inline-size;
}
.oj-top {
  align-items: end;
  margin-bottom: var(--portal-gap);
}
.hub-tabs, .hub-tools, .hub-tabs a, .oj-toggle button, .oj-labels button, .oj-level, .workbench-link {
  display: flex;
  align-items: center;
}
.hub-tabs {
  gap: clamp(18px, 2.2vw, 36px);
  color: var(--portal-secondary);
}
.hub-tabs a {
  gap: 8px;
  padding: 8px 2px 16px;
  font-size: 15px;
  font-weight: 500;
  border-bottom: 3px solid transparent;
  margin-bottom: -1px;
}
.hub-tabs .el-icon { font-size: 18px; }
.hub-tabs a.selected {
  color: var(--student-accent);
  font-weight: 650;
  border-color: currentColor;
}
.hub-tools {
  gap: 16px;
  flex-wrap: wrap;
  padding-bottom: 12px;
}
.oj .oj-toggle {
  margin: 0;
  width: auto;
  color: var(--portal-secondary);
  font-size: 13px;
}
.oj .oj-toggle button {
  gap: 5px;
  justify-content: center;
  padding: 7px 12px;
  min-height: 32px;
  white-space: nowrap;
}
.oj-toggle .el-icon { font-size: 16px; }
.oj .oj-toggle button:is(.active, :hover) {
  color: var(--student-accent);
  background: var(--student-accent-soft);
}
.oj .oj-views {
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  background: var(--student-surface);
  padding: 3px;
}
.oj-filters {
  gap: 12px;
  padding: 18px 20px 12px;
}
.bank-search {
  width: 100%;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 110px minmax(110px, 17%) auto;
  gap: 10px;
}
.bank-search > * { min-width: 0; height: 38px; }
.bank-search select {
  padding-inline: 10px;
  background: var(--student-surface);
  color: var(--portal-secondary);
  border: 1px solid var(--portal-control-border);
  border-radius: var(--el-border-radius-base);
  text-overflow: ellipsis;
}
.oj .bank-search .oj-button {
  color: var(--student-accent);
  background: var(--student-accent-soft);
  border-color: transparent;
}
.oj .bank-search .oj-button:hover:not(:disabled) { border-color: currentColor; }
.bank-list .oj-labels {
  background: var(--student-shell-bg);
  font-weight: 500;
}
.oj-labels button, .oj-level { justify-content: center; gap: 4px; }
.oj-labels button .el-icon { font-size: 13px; }
.oj-labels .sorted, .oj-labels button:hover, .hub-tabs a:hover { color: var(--student-accent); }
article.oj-question { padding-block: 11px; }
.oj-question .oj-best { font-weight: 600; }
.oj-question .oj-id { font-size: 12px; }
.difficulty-bars { display: flex; align-items: end; gap: 2px; }
.difficulty-bars i { width: 3px; height: 5px; border-radius: 1px; background: currentColor; }
.difficulty-bars i:nth-child(2) { height: 9px; }
.difficulty-bars i:last-child { height: 13px; }
.d0 .difficulty-bars i:not(:first-child), .d1 .difficulty-bars i:last-child { opacity: .24; }

.oj-feature { overflow-wrap: anywhere; overflow: hidden; }
.feature-art {
  padding: 16px 20px 10px;
  background: var(--student-accent-soft);
}
.oj-feature .oj-pad { padding-top: 16px; }
.feature-art .oj-overline { color: var(--student-accent); gap: 7px; }
.oj-illustration {
  display: block;
  width: min(100%, 218px);
  margin: -7px auto 0;
  color: var(--student-text);
}
.oj-feature h2 { margin: 4px 0; }
.oj-feature p { color: var(--student-muted); font-size: 13px; }
.oj .oj-feature .primary {
  margin-top: 18px;
  width: 100%;
  color: var(--brand-on-solid);
  border: none;
  background: var(--brand-solid);
}
.oj .oj-feature .primary:hover { background: var(--practice-deep); color: var(--practice-on-solid); }
.bank-progress .oj-link, .hub-tools .oj-link { font-size: 13px; color: var(--student-accent); }
.bank-progress .oj-bars { gap: 4px; margin: 12px 0; }
.bank-progress .oj-bars i { border-radius: 3px; min-width: 0; }
.progress-legend { gap: 6px; }
.progress-legend small { display: flex; align-items: center; gap: 5px; font-size: 12px; }
.progress-legend small::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--student-border);
}
.progress-legend small:first-child::before { background: var(--practice-accent); }
.progress-legend small:nth-child(2)::before { background: var(--book-gold); }
.workbench-link { gap: 10px; font-weight: 600; padding-block: 16px; }
.workbench-link .el-icon:first-child { font-size: 19px; color: var(--student-accent); }
.workbench-link .el-icon:last-child { margin-left: auto; color: var(--student-muted); }
.workbench-link:hover { border-color: var(--student-accent); color: var(--student-accent); }
.oj .alternate-view {
  grid-template-columns: minmax(0, 1fr);
}
.oj-subjects {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(335px, 100%), 1fr));
  gap: 1px;
  background: var(--portal-line);
  border-top: 1px solid var(--portal-line);
  border-radius: 0 0 14px 14px;
  overflow: hidden;
}
.oj-subject {
  padding: 18px;
  background: var(--student-surface);
}
.oj-subject .oj-between {
  margin-bottom: 10px;
}
.oj-subject a {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: baseline;
  gap: 10px;
  padding: 8px 0;
  overflow-wrap: anywhere;
}
.oj-subject a strong {
  font-size: 14px;
  font-weight: 500;
}
.oj-subject a:hover {
  color: var(--practice-accent);
}
/* 侧栏可收起，按题库实际宽度安排推荐区与筛选控件。 */
@container (max-width: 940px) {
  .oj-grid { grid-template-columns: minmax(0, 1fr); }
  .oj-rail { grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: start; }
  .oj-feature { grid-row: span 2; }
}
@container (max-width: 780px) {
  .oj-top { border: 0; gap: 12px; margin-bottom: 12px; }
  .hub-tabs { width: 100%; border-bottom: 1px solid var(--student-border); }
  .hub-tabs a { padding-block: 4px 11px; }
  .hub-tools { width: 100%; gap: 8px; justify-content: space-between; padding: 0; }
  .hub-tools small { order: 1; }
  .oj-filters { padding: 14px; }
  .bank-search { grid-template-columns: minmax(0, 1fr) 94px 108px auto; gap: 8px; }
}
@container (max-width: 560px) {
  .oj-rail { grid-template-columns: minmax(0, 1fr); }
  .hub-tabs { justify-content: space-between; gap: 4px; }
  .hub-tabs a { font-size: 14px; }
  .hub-tabs .el-icon, .difficulty-bars { display: none; }
  .bank-search { grid-template-columns: minmax(90px, 1fr) minmax(0, 1.15fr) auto; }
  .bank-search .el-input { grid-column: 1 / -1; }
  .bank-search select, .oj .bank-search .oj-button { padding-inline: 6px; font-size: 13px; }
  .oj .oj-toggle button { padding-inline: 8px; min-height: 36px; }
  .oj .oj-filters .oj-toggle { flex: 1; justify-content: space-between; }
  .oj .oj-question { gap: 6px; }
  .oj-labels button { gap: 1px; }
  .hub-tools:has(.oj-link) .oj-views .el-icon { display: none; }
}
@container (max-width: 360px) {
  .oj-filters { padding-inline: 10px; }
  .oj .oj-filters button, .hub-tools:has(.oj-link) .oj-views button { padding-inline: 5px; }
  .oj-filters .oj-toggle .el-icon, .bank-search .oj-button .el-icon { display: none; }
  .hub-tools small { font-size: 12px; }
}
</style>
