<template>
  <div class="pool-monitor">
    <section class="pm-kpis">
      <article class="pm-kpi accent-slate">
        <div class="pm-kpi-icon">
          <el-icon :size="20"><Grid /></el-icon>
        </div>
        <div class="pm-kpi-body">
          <span class="pm-kpi-label">总槽位</span>
          <strong class="pm-kpi-value">{{ summary.total }}</strong>
        </div>
      </article>
      <article class="pm-kpi accent-orange">
        <div class="pm-kpi-icon">
          <el-icon :size="20"><VideoPlay /></el-icon>
        </div>
        <div class="pm-kpi-body">
          <span class="pm-kpi-label">Busy</span>
          <strong class="pm-kpi-value">{{ summary.busy }}</strong>
        </div>
      </article>
      <article class="pm-kpi accent-green">
        <div class="pm-kpi-icon">
          <el-icon :size="20"><CircleCheck /></el-icon>
        </div>
        <div class="pm-kpi-body">
          <span class="pm-kpi-label">Idle</span>
          <strong class="pm-kpi-value">{{ summary.idle }}</strong>
        </div>
      </article>
      <article class="pm-kpi" :class="loadKpiAccent">
        <div class="pm-kpi-icon">
          <el-icon :size="20"><Odometer /></el-icon>
        </div>
        <div class="pm-kpi-body">
          <span class="pm-kpi-label">占用率</span>
          <strong class="pm-kpi-value">{{ loadRateText }}</strong>
          <span class="pm-load-chip" :class="loadChipClass">{{ loadStatusText }}</span>
        </div>
      </article>
    </section>

    <div class="pm-toolbar">
      <div class="pm-toolbar__left">
        <el-select v-model="selectedMode" style="width: 160px" size="default" @change="refreshAll">
          <el-option label="全部模式" value="" />
          <el-option label="workflow" value="workflow" />
          <el-option label="advanced-chat" value="advanced-chat" />
        </el-select>
        <el-button :icon="Refresh" @click="refreshAll">刷新</el-button>
      </div>
      <el-button type="warning" plain :icon="Warning" @click="handleReclaim">回收僵死槽位</el-button>
    </div>

    <section class="pm-panels">
      <div class="pm-card">
        <div class="pm-card-head">
          <div class="pm-card-head__left">
            <span class="head-accent head-accent--blue"></span>
            <div>
              <h3 class="pm-card-title">队列状态</h3>
              <span class="pm-card-sub">实时排队 / 超时丢弃</span>
            </div>
          </div>
        </div>
        <div class="pm-card-body">
          <div v-if="queueStats.length === 0" class="pm-empty">
            <el-empty description="暂无排队数据" :image-size="60" />
          </div>
          <div v-for="q in queueStats" :key="q.appMode" class="pm-queue-row">
            <div class="pm-queue-left">
              <span class="pm-queue-badge">{{ q.appMode }}</span>
              <span class="pm-queue-meta">运行入口排队长度</span>
            </div>
            <div class="pm-queue-values">
              <div class="pm-queue-item">
                <span class="pm-queue-num">{{ q.queueSize }}</span>
                <span class="pm-queue-sub">排队</span>
              </div>
              <span class="pm-queue-sep">/</span>
              <div class="pm-queue-item">
                <span class="pm-queue-num pm-queue-num--warn">{{ q.droppedCount }}</span>
                <span class="pm-queue-sub">丢弃</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="pm-card">
        <div class="pm-card-head">
          <div class="pm-card-head__left">
            <span class="head-accent head-accent--green"></span>
            <div>
              <h3 class="pm-card-title">槽位扩缩容</h3>
              <span class="pm-card-sub">自动在 Dify 创建 App，并按序号管理</span>
            </div>
          </div>
        </div>
        <div class="pm-card-body">
          <div class="pm-scale-group">
            <span class="pm-scale-label">快速增加</span>
            <div class="pm-scale-btns">
              <el-button size="small" type="primary" @click="handleBatchCreate(1)">+1</el-button>
              <el-button size="small" type="primary" @click="handleBatchCreate(5)">+5</el-button>
              <el-button size="small" type="primary" @click="handleBatchCreate(10)">+10</el-button>
            </div>
          </div>
          <div class="pm-scale-group">
            <span class="pm-scale-label">快速删除</span>
            <div class="pm-scale-btns">
              <el-button size="small" type="danger" plain @click="handleBatchRemove(1)">-1</el-button>
              <el-button size="small" type="danger" plain @click="handleBatchRemove(5)">-5</el-button>
              <el-button size="small" type="danger" plain @click="handleBatchRemove(10)">-10</el-button>
            </div>
          </div>
          <p class="pm-scale-tip">删除从最新创建的槽位开始，仅删除 Idle 状态的槽位</p>
          <el-divider />
          <div class="pm-scale-group">
            <span class="pm-scale-label">手动添加已有 App</span>
            <div class="pm-manual-row">
              <el-input v-model="createForm.appId" placeholder="Dify App ID" style="width: 220px" size="small" />
              <el-select v-model="createForm.appMode" style="width: 140px" size="small">
                <el-option label="workflow" value="workflow" />
                <el-option label="advanced-chat" value="advanced-chat" />
              </el-select>
              <el-button type="primary" size="small" :icon="Plus" @click="handleCreateSlot">添加</el-button>
            </div>
          </div>
        </div>
      </div>
    </section>

    <div class="pm-card pm-card--table">
      <div class="pm-card-head">
        <div class="pm-card-head__left">
          <span class="head-accent head-accent--primary"></span>
          <div>
            <h3 class="pm-card-title">槽位明细</h3>
            <span class="pm-card-sub">状态、占用者、锁定时间、人工干预</span>
          </div>
        </div>
      </div>
      <div class="pm-card-body pm-card-body--flush">
        <el-table :data="slots" stripe class="pm-table">
          <el-table-column prop="appId" label="App ID" min-width="220" show-overflow-tooltip />
          <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
          <el-table-column prop="appMode" label="模式" width="140" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <span class="pm-status" :class="row.status === 'busy' ? 'is-busy' : 'is-idle'">
                <span class="pm-status-dot"></span>{{ row.status === 'busy' ? 'BUSY' : 'IDLE' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="占用用户" min-width="200">
            <template #default="{ row }">{{ formatUserName(row.lockedByUserId) }}</template>
          </el-table-column>
          <el-table-column label="锁定时间" min-width="180">
            <template #default="{ row }">{{ formatLockTime(row.lockedAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="240" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="warning" plain :disabled="row.status !== 'busy'" @click="handleForceRelease(row.appId)">强制释放</el-button>
              <el-button size="small" type="danger" plain :disabled="row.status !== 'idle'" @click="handleRemove(row.appId)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <div class="pm-card pm-card--table">
      <div class="pm-card-head">
        <div class="pm-card-head__left">
          <span class="head-accent head-accent--slate"></span>
          <div>
            <h3 class="pm-card-title">最近运维审计</h3>
            <span class="pm-card-sub">增删槽位、强制释放、回收记录</span>
          </div>
        </div>
      </div>
      <div class="pm-card-body pm-card-body--flush">
        <el-table :data="audits" stripe class="pm-table">
          <el-table-column label="时间" min-width="180">
            <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="动作" width="120">
            <template #default="{ row }">
              <span class="pm-action-tag" :class="actionClass(row.action)">{{ row.action }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="appMode" label="模式" width="140" />
          <el-table-column label="App ID" min-width="240" show-overflow-tooltip>
            <template #default="{ row }">{{ row.appId || '-' }}</template>
          </el-table-column>
          <el-table-column label="操作者" min-width="200">
            <template #default="{ row }">{{ formatUserName(row.operatorUserId) }}</template>
          </el-table-column>
          <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip />
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, Grid, Odometer, Plus, Refresh, VideoPlay, Warning } from '@element-plus/icons-vue'
import workflowPoolApi, { type PoolAuditRecord, type PoolQueueStats, type PoolSlot, type PoolStats } from '@/api/workflowPoolApi'
import userApi from '@/api/userApi'
import { formatDateTime } from '@/utils/executionTraceFormat'

const selectedMode = ref('')
const stats = ref<PoolStats[]>([])
const queueStats = ref<PoolQueueStats[]>([])
const audits = ref<PoolAuditRecord[]>([])
const slots = ref<PoolSlot[]>([])
const createForm = ref({ appId: '', appMode: 'workflow' })
const userNameMap = ref<Map<string, string>>(new Map())
let timer: number | null = null

const summary = computed(() => {
  const totalBusy = stats.value.reduce((sum, s) => sum + (s.busyCount || 0), 0)
  const totalIdle = stats.value.reduce((sum, s) => sum + (s.idleCount || 0), 0)
  return { total: totalBusy + totalIdle, busy: totalBusy, idle: totalIdle }
})

const loadRate = computed(() => {
  if (!summary.value.total) return 0
  return summary.value.busy / summary.value.total
})

const loadRateText = computed(() => `${(loadRate.value * 100).toFixed(1)}%`)
const loadChipClass = computed(() => {
  if (loadRate.value > 0.8) return 'is-danger'
  if (loadRate.value > 0.5) return 'is-warning'
  return 'is-normal'
})
const loadStatusText = computed(() => {
  if (loadRate.value > 0.8) return '高压'
  if (loadRate.value > 0.5) return '关注'
  return '健康'
})
const loadKpiAccent = computed(() => {
  if (loadRate.value > 0.8) return 'accent-red'
  if (loadRate.value > 0.5) return 'accent-orange'
  return 'accent-green'
})

function actionClass(action: string) {
  const a = (action || '').toLowerCase()
  if (a.includes('create') || a.includes('add')) return 'pm-action--create'
  if (a.includes('remove') || a.includes('delete')) return 'pm-action--remove'
  if (a.includes('release') || a.includes('reclaim')) return 'pm-action--release'
  return ''
}

async function refreshAll() {
  const mode = selectedMode.value || undefined
  const [statsRes, queueRes, auditRes] = await Promise.all([
    workflowPoolApi.getAdminStats(mode, true),
    workflowPoolApi.getQueueStats(mode),
    workflowPoolApi.getAudits(50)
  ])
  stats.value = statsRes
  queueStats.value = queueRes
  audits.value = auditRes
  slots.value = statsRes.flatMap(s => s.slots || [])
}

async function loadUserNameMap() {
  try {
    const first = await userApi.listUsers({ page: 1, size: 500 })
    const all = [...(first?.items ?? [])]
    const total = first?.total ?? all.length
    const pageSize = 500
    const totalPages = Math.max(1, Math.ceil(total / pageSize))
    for (let p = 2; p <= totalPages; p++) {
      const res = await userApi.listUsers({ page: p, size: pageSize })
      all.push(...(res?.items ?? []))
    }
    const map = new Map<string, string>()
    for (const u of all) {
      map.set(u.id, u.username || u.email || '未知用户')
    }
    userNameMap.value = map
  } catch {
    // ignore
  }
}

function formatUserName(userId?: string | null): string {
  if (!userId) return '-'
  return userNameMap.value.get(userId) || '未知用户'
}

function formatLockTime(raw?: string | null): string {
  return formatDateTime(raw)
}

async function handleCreateSlot() {
  if (!createForm.value.appId.trim()) {
    ElMessage.warning('请先输入 AppId')
    return
  }
  await workflowPoolApi.createSlot({ appId: createForm.value.appId.trim(), appMode: createForm.value.appMode })
  ElMessage.success('新增成功')
  createForm.value.appId = ''
  await refreshAll()
}

async function handleBatchCreate(count: number) {
  try {
    const result = await workflowPoolApi.batchCreate({ count, appMode: createForm.value.appMode })
    ElMessage.success(`已创建 ${result.count} 个 App 并添加到池`)
    await refreshAll()
  } catch (e: any) {
    ElMessage.error(e?.message || '批量创建失败')
  }
}

async function handleBatchRemove(count: number) {
  try {
    await ElMessageBox.confirm(`确认删除最近创建的 ${count} 个 Idle 槽位？`, '提示', { type: 'warning' })
    const result = await workflowPoolApi.batchRemove(count, createForm.value.appMode)
    ElMessage.success(`已删除 ${result.count} 个槽位`)
    await refreshAll()
  } catch (e: any) {
    if (e !== 'cancel') {
      ElMessage.error(e?.message || '批量删除失败')
    }
  }
}

async function handleForceRelease(appId: string) {
  try {
    await ElMessageBox.confirm(`确认强制释放 ${appId}？`, '提示', { type: 'warning' })
    await workflowPoolApi.forceRelease(appId, 'teacher manual force release')
    ElMessage.success('已强制释放')
    await refreshAll()
  } catch (e: any) {
    if (e !== 'cancel') {
      ElMessage.error(e?.message || '强制释放失败')
    }
  }
}

async function handleRemove(appId: string) {
  try {
    await ElMessageBox.confirm(`确认删除槽位 ${appId}？`, '提示', { type: 'warning' })
    await workflowPoolApi.removeSlot(appId, 'teacher remove idle slot')
    ElMessage.success('删除成功')
    await refreshAll()
  } catch (e: any) {
    if (e !== 'cancel') {
      ElMessage.error(e?.message || '删除失败')
    }
  }
}

async function handleReclaim() {
  const mode = selectedMode.value || undefined
  const r = await workflowPoolApi.reclaim(mode)
  ElMessage.success(`已回收 ${r.reclaimed} 个槽位`)
  await refreshAll()
}

onMounted(async () => {
  await Promise.all([refreshAll(), loadUserNameMap()])
  timer = window.setInterval(refreshAll, 10000)
})

onUnmounted(() => {
  if (timer != null) window.clearInterval(timer)
})
</script>

<style scoped>
.pool-monitor {
  display: flex;
  flex-direction: column;
  gap: 16px;
  animation: fade-in 0.3s ease-out;
}

@keyframes fade-in {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

/* ===== KPIs ===== */
.pm-kpis {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.pm-kpi {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 20px 22px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  border-left: 3px solid var(--card-border);
  box-shadow: var(--card-shadow);
  transition: box-shadow 0.2s ease;
}

.pm-kpi:hover {
  box-shadow: var(--card-shadow-hover);
}

.pm-kpi.accent-slate  { border-left-color: #64748b; }
.pm-kpi.accent-orange { border-left-color: #f59e0b; }
.pm-kpi.accent-green  { border-left-color: #00B578; }
.pm-kpi.accent-red    { border-left-color: #ef4444; }

.pm-kpi-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.accent-slate  .pm-kpi-icon { background: rgba(100,116,139,0.1);  color: #64748b; }
.accent-orange .pm-kpi-icon { background: rgba(245,158,11,0.1);  color: #f59e0b; }
.accent-green  .pm-kpi-icon { background: rgba(0,181,120,0.1);   color: #00B578; }
.accent-red    .pm-kpi-icon { background: rgba(239,68,68,0.1);   color: #ef4444; }

.pm-kpi-body {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.pm-kpi-label {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.pm-kpi-value {
  font-size: 26px;
  font-weight: 750;
  color: var(--text-color);
  font-variant-numeric: tabular-nums;
  line-height: 1.15;
}

.pm-load-chip {
  margin-top: 3px;
  display: inline-block;
  width: fit-content;
  padding: 1px 9px;
  border-radius: 10px;
  font-size: 11.5px;
  font-weight: 650;
}

.pm-load-chip.is-normal {
  color: #00B578;
  background: rgba(0,181,120,0.1);
}

.pm-load-chip.is-warning {
  color: #f59e0b;
  background: rgba(245,158,11,0.1);
}

.pm-load-chip.is-danger {
  color: #ef4444;
  background: rgba(239,68,68,0.1);
}

/* ===== Toolbar ===== */
.pm-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  padding: 14px 18px;
  box-shadow: var(--card-shadow);
}

.pm-toolbar__left {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ===== Panels Grid ===== */
.pm-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

/* ===== Card ===== */
.pm-card {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  box-shadow: var(--card-shadow);
  overflow: hidden;
}

.pm-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 20px;
  border-bottom: 1px solid var(--card-border);
  background: var(--panel-bg);
}

.pm-card-head__left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.head-accent {
  width: 3px;
  height: 32px;
  border-radius: 2px;
  flex-shrink: 0;
}

.head-accent--primary { background: var(--el-color-primary); }
.head-accent--blue    { background: #3b82f6; }
.head-accent--green   { background: #00B578; }
.head-accent--slate   { background: #64748b; }

.pm-card-title {
  margin: 0 0 2px;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
}

.pm-card-sub {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.pm-card-body {
  padding: 16px 20px;
}

.pm-card-body--flush {
  padding: 0;
}

.pm-empty {
  padding: 24px;
}

/* ===== Queue Rows ===== */
.pm-queue-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 0;
  border-bottom: 1px dashed var(--card-border);
}

.pm-queue-row:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.pm-queue-row:first-child {
  padding-top: 0;
}

.pm-queue-left {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.pm-queue-badge {
  display: inline-block;
  width: fit-content;
  padding: 1px 9px;
  border-radius: 6px;
  background: rgba(0,181,120,0.08);
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 650;
  font-family: ui-monospace, SFMono-Regular, monospace;
}

.pm-queue-meta {
  font-size: 12px;
  color: var(--text-color-secondary);
}

.pm-queue-values {
  display: flex;
  align-items: center;
  gap: 10px;
}

.pm-queue-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
}

.pm-queue-num {
  font-size: 24px;
  font-weight: 750;
  color: var(--text-color);
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.pm-queue-num--warn {
  color: var(--admin-warning-text);
}

.pm-queue-sub {
  font-size: 10px;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.pm-queue-sep {
  color: var(--card-border);
  font-size: 18px;
}

/* ===== Scale Controls ===== */
.pm-scale-group {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.pm-scale-group:last-child {
  margin-bottom: 0;
}

.pm-scale-label {
  font-size: 13px;
  font-weight: 650;
  color: var(--text-color);
  min-width: 96px;
  flex-shrink: 0;
}

.pm-scale-btns {
  display: flex;
  gap: 6px;
}

.pm-scale-tip {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.pm-manual-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

/* ===== Table ===== */
.pm-table {
  width: 100%;
}

.pm-table :deep(.el-table__header th) {
  font-weight: 600;
  color: var(--text-color);
  background: var(--surface-muted);
}

.pm-table :deep(.el-table__body tr:hover > td) {
  background: var(--admin-table-row-hover);
}

/* ===== Status indicator ===== */
.pm-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 10px;
  padding: 2px 10px;
  font-size: 12px;
  font-weight: 650;
}

.pm-status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.pm-status.is-idle {
  background: rgba(0,181,120,0.08);
  color: #00B578;
}

.pm-status.is-idle .pm-status-dot {
  background: #00B578;
}

.pm-status.is-busy {
  background: rgba(245,158,11,0.08);
  color: #f59e0b;
}

.pm-status.is-busy .pm-status-dot {
  background: #f59e0b;
}

/* ===== Audit action tags ===== */
.pm-action-tag {
  display: inline-block;
  padding: 2px 9px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
}

.pm-action--create {
  background: rgba(0,181,120,0.08);
  color: #00B578;
}

.pm-action--remove {
  background: rgba(239,68,68,0.08);
  color: #ef4444;
}

.pm-action--release {
  background: rgba(245,158,11,0.08);
  color: #f59e0b;
}

/* ===== Responsive ===== */
@media (max-width: 1200px) {
  .pm-kpis {
    grid-template-columns: repeat(2, 1fr);
  }
  .pm-panels {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .pm-toolbar {
    flex-direction: column;
    align-items: stretch;
  }
  .pm-toolbar__left {
    flex-wrap: wrap;
  }
  .pm-kpis {
    grid-template-columns: 1fr;
  }
  .pm-scale-group {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}
</style>

