<template>
  <div class="pool-monitor">
    <section class="pm-kpis">
      <article class="pm-kpi">
        <span class="pm-kpi-bar"></span>
        <span class="pm-kpi-label">总槽位</span>
        <strong class="pm-kpi-value">{{ summary.total }}</strong>
      </article>
      <article class="pm-kpi">
        <span class="pm-kpi-bar"></span>
        <span class="pm-kpi-label">Busy</span>
        <strong class="pm-kpi-value">{{ summary.busy }}</strong>
      </article>
      <article class="pm-kpi">
        <span class="pm-kpi-bar"></span>
        <span class="pm-kpi-label">Idle</span>
        <strong class="pm-kpi-value">{{ summary.idle }}</strong>
      </article>
      <article class="pm-kpi">
        <span class="pm-kpi-bar pm-kpi-bar--accent"></span>
        <span class="pm-kpi-label">占用率</span>
        <strong class="pm-kpi-value">{{ loadRateText }}</strong>
        <span class="pm-load-chip" :class="loadChipClass">{{ loadStatusText }}</span>
      </article>
    </section>

    <div class="pm-toolbar">
      <div class="pm-toolbar__left">
        <el-select v-model="selectedMode" style="width: 160px" size="default" @change="refreshAll">
          <el-option label="全部模式" value="" />
          <el-option label="workflow" value="workflow" />
          <el-option label="advanced-chat" value="advanced-chat" />
        </el-select>
        <el-button @click="refreshAll">刷新</el-button>
      </div>
      <el-button type="warning" plain @click="handleReclaim">回收僵死槽位</el-button>
    </div>

    <section class="pm-panels">
      <div class="pm-card">
        <div class="pm-card-head">
          <h3 class="pm-card-title">队列状态</h3>
          <span class="pm-card-sub">实时排队 / 超时丢弃</span>
        </div>
        <div class="pm-card-body">
          <div v-if="queueStats.length === 0" class="pm-empty">暂无排队数据</div>
          <div v-for="q in queueStats" :key="q.appMode" class="pm-queue-row">
            <div>
              <div class="pm-queue-mode">{{ q.appMode }}</div>
              <div class="pm-queue-meta">运行入口排队长度</div>
            </div>
            <div class="pm-queue-values">
              <span class="pm-queue-num">{{ q.queueSize }}</span>
              <span class="pm-queue-sep">/</span>
              <span class="pm-queue-drop">{{ q.droppedCount }}</span>
            </div>
          </div>
        </div>
      </div>

      <div class="pm-card">
        <div class="pm-card-head">
          <h3 class="pm-card-title">槽位扩缩容</h3>
          <span class="pm-card-sub">自动在 Dify 创建 App 并按序号管理</span>
        </div>
        <div class="pm-card-body">
          <div class="pm-scale-row">
            <span class="pm-scale-label">快速增加</span>
            <el-button size="small" type="primary" @click="handleBatchCreate(1)">+1</el-button>
            <el-button size="small" type="primary" @click="handleBatchCreate(5)">+5</el-button>
            <el-button size="small" type="primary" @click="handleBatchCreate(10)">+10</el-button>
          </div>
          <div class="pm-scale-row">
            <span class="pm-scale-label">快速删除</span>
            <el-button size="small" type="danger" plain @click="handleBatchRemove(1)">-1</el-button>
            <el-button size="small" type="danger" plain @click="handleBatchRemove(5)">-5</el-button>
            <el-button size="small" type="danger" plain @click="handleBatchRemove(10)">-10</el-button>
          </div>
          <p class="pm-scale-tip">删除从最新创建的槽位开始，仅删除 Idle 状态的槽位</p>
          <el-divider />
          <div class="pm-manual">
            <span class="pm-scale-label">手动添加已有 App</span>
            <div class="pm-manual-row">
              <el-input v-model="createForm.appId" placeholder="输入 Dify App ID" style="width: 240px" size="small" />
              <el-select v-model="createForm.appMode" style="width: 140px" size="small">
                <el-option label="workflow" value="workflow" />
                <el-option label="advanced-chat" value="advanced-chat" />
              </el-select>
              <el-button type="primary" size="small" @click="handleCreateSlot">添加</el-button>
            </div>
          </div>
        </div>
      </div>
    </section>

    <div class="pm-card pm-card--table">
      <div class="pm-card-head">
        <h3 class="pm-card-title">槽位明细</h3>
        <span class="pm-card-sub">状态、占用者、锁定时间、人工干预</span>
      </div>
      <div class="pm-card-body pm-card-body--flush">
        <el-table :data="slots" stripe class="pm-table">
          <el-table-column prop="appId" label="App ID" min-width="220" />
          <el-table-column prop="name" label="名称" min-width="160" />
          <el-table-column prop="appMode" label="模式" width="140" />
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <span class="pm-status" :class="row.status === 'busy' ? 'is-busy' : 'is-idle'">
                <i></i>{{ row.status === 'busy' ? 'BUSY' : 'IDLE' }}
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
        <h3 class="pm-card-title">最近运维审计</h3>
        <span class="pm-card-sub">增删槽位、强制释放、回收记录</span>
      </div>
      <div class="pm-card-body pm-card-body--flush">
        <el-table :data="audits" stripe class="pm-table">
          <el-table-column prop="createdAt" label="时间" min-width="180" />
          <el-table-column prop="action" label="动作" width="140" />
          <el-table-column prop="appMode" label="模式" width="140" />
          <el-table-column label="App ID" min-width="240">
            <template #default="{ row }">{{ row.appId || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作者" min-width="200">
            <template #default="{ row }">{{ formatUserName(row.operatorUserId) }}</template>
          </el-table-column>
          <el-table-column prop="reason" label="原因" min-width="180" />
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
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
      map.set(u.id, u.username || u.email || u.id)
    }
    userNameMap.value = map
  } catch {
    // ignore
  }
}

function formatUserName(userId?: string | null): string {
  if (!userId) return '—'
  return userNameMap.value.get(userId) || userId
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
    await ElMessageBox.confirm(`确认强制释放 ${appId} ?`, '提示', { type: 'warning' })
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
    await ElMessageBox.confirm(`确认删除槽位 ${appId} ?`, '提示', { type: 'warning' })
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
  --pm-primary: var(--el-color-primary);
  --pm-text: var(--text-color);
  --pm-muted: var(--text-color-secondary);
  --pm-border: var(--card-border);
  --pm-bg: var(--card-bg);
  --pm-bg-page: var(--bg-color);
  --pm-success-soft: color-mix(in srgb, var(--status-success-color) 12%, var(--pm-bg));
  --pm-success-text: var(--status-success-color);
  --pm-warning-soft: color-mix(in srgb, var(--el-color-warning) 12%, var(--pm-bg));
  --pm-warning-text: #b45309;
  --pm-danger-soft: color-mix(in srgb, var(--el-color-danger) 12%, var(--pm-bg));
  --pm-danger-text: var(--el-color-danger);
  --pm-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  padding: 0;
  max-width: 100%;
}

.pm-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: var(--pm-bg);
  border: 1px solid var(--pm-border);
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 16px;
  box-shadow: var(--pm-shadow);
}

.pm-toolbar__left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pm-kpis {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  margin-bottom: 20px;
}

.pm-kpi {
  position: relative;
  padding: 16px 20px 16px 24px;
  background: var(--pm-bg);
  border: 1px solid var(--pm-border);
  border-radius: 10px;
  box-shadow: var(--pm-shadow);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pm-kpi-bar {
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 0 2px 2px 0;
  background: var(--pm-muted);
  opacity: 0.5;
}

.pm-kpi-bar--accent {
  background: var(--pm-primary);
  opacity: 1;
}

.pm-kpi-label {
  font-size: 12px;
  color: var(--pm-muted);
}

.pm-kpi-value {
  font-size: 26px;
  font-weight: 700;
  color: var(--pm-text);
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.pm-load-chip {
  margin-top: 4px;
  display: inline-block;
  width: fit-content;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 600;
}

.pm-load-chip.is-normal {
  color: var(--pm-success-text);
  background: var(--pm-success-soft);
}

.pm-load-chip.is-warning {
  color: var(--el-color-warning);
  background: var(--pm-warning-soft);
}

.pm-load-chip.is-danger {
  color: var(--pm-danger-text);
  background: var(--pm-danger-soft);
}

.pm-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 20px;
}

.pm-card {
  background: var(--pm-bg);
  border: 1px solid var(--pm-border);
  border-radius: 10px;
  box-shadow: var(--pm-shadow);
  overflow: hidden;
}

.pm-card--table {
  margin-bottom: 20px;
}

.pm-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 20px;
  border-bottom: 1px solid var(--pm-border);
  background: var(--panel-bg);
}

.pm-card-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--pm-text);
}

.pm-card-sub {
  font-size: 12px;
  color: var(--pm-muted);
}

.pm-card-body {
  padding: 16px 20px;
}

.pm-card-body--flush {
  padding: 0;
}

.pm-empty {
  text-align: center;
  padding: 24px;
  color: var(--pm-muted);
  font-size: 13px;
}

.pm-queue-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 0;
  border-bottom: 1px dashed var(--pm-border);
}

.pm-queue-row:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.pm-queue-row:first-child {
  padding-top: 0;
}

.pm-queue-mode {
  color: var(--pm-text);
  font-size: 14px;
  font-weight: 600;
}

.pm-queue-meta {
  color: var(--pm-muted);
  font-size: 12px;
  margin-top: 2px;
}

.pm-queue-values {
  font-variant-numeric: tabular-nums;
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.pm-queue-num {
  color: var(--pm-text);
  font-size: 22px;
  font-weight: 700;
}

.pm-queue-sep {
  color: var(--pm-muted);
  margin: 0 2px;
}

.pm-queue-drop {
  color: var(--pm-warning-text);
  font-size: 16px;
  font-weight: 600;
}

.pm-scale-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.pm-scale-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--pm-text);
  min-width: 72px;
}

.pm-scale-tip {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--pm-muted);
}

.pm-manual {
  margin-top: 4px;
}

.pm-manual .pm-scale-label {
  display: block;
  margin-bottom: 8px;
}

.pm-manual-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.pm-table {
  width: 100%;
}

.pm-table :deep(.el-table__header th) {
  font-weight: 600;
  color: var(--pm-text);
  background: var(--panel-bg);
}

.pm-table :deep(.el-table__body tr:hover > td) {
  background: rgba(0, 181, 120, 0.04);
}

.pm-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 10px;
  padding: 2px 10px;
  font-size: 12px;
  font-weight: 600;
}

.pm-status i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.pm-status.is-idle {
  background: var(--pm-success-soft);
  color: var(--pm-success-text);
}

.pm-status.is-idle i {
  background: var(--status-success-color);
}

.pm-status.is-busy {
  background: var(--pm-warning-soft);
  color: var(--el-color-warning);
}

.pm-status.is-busy i {
  background: var(--el-color-warning);
}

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
}
</style>
