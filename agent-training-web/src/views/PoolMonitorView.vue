<template>
  <div class="pool-monitor">
    <section class="monitor-hero">
      <div>
        <h2>App 池运维控制台</h2>
        <p>实时监控池容量、排队积压与槽位健康，支持管理员直接增删与人工干预。</p>
      </div>
      <div class="hero-actions">
        <el-select v-model="selectedMode" style="width: 180px" @change="refreshAll">
          <el-option label="全部模式" value="" />
          <el-option label="workflow" value="workflow" />
          <el-option label="advanced-chat" value="advanced-chat" />
        </el-select>
        <el-button @click="refreshAll">刷新</el-button>
        <el-button type="warning" plain @click="handleReclaim">回收僵死槽位</el-button>
      </div>
    </section>

    <section class="kpi-grid">
      <article class="kpi-card">
        <span class="kpi-label">总槽位</span>
        <strong class="kpi-value">{{ summary.total }}</strong>
      </article>
      <article class="kpi-card">
        <span class="kpi-label">Busy</span>
        <strong class="kpi-value">{{ summary.busy }}</strong>
      </article>
      <article class="kpi-card">
        <span class="kpi-label">Idle</span>
        <strong class="kpi-value">{{ summary.idle }}</strong>
      </article>
      <article class="kpi-card">
        <span class="kpi-label">占用率</span>
        <strong class="kpi-value">{{ loadRateText }}</strong>
        <span class="load-chip" :class="loadChipClass">{{ loadStatusText }}</span>
      </article>
    </section>

    <section class="panel-grid">
      <el-card shadow="never" class="panel-card">
        <template #header>
          <div class="panel-head">
            <span>队列状态</span>
            <span class="panel-sub">实时排队 / 超时丢弃</span>
          </div>
        </template>
        <div v-for="q in queueStats" :key="q.appMode" class="queue-row">
          <div>
            <div class="queue-mode">{{ q.appMode }}</div>
            <div class="queue-meta">运行入口排队长度</div>
          </div>
          <div class="queue-values">
            <span class="queue-num">{{ q.queueSize }}</span>
            <span class="queue-sep">/</span>
            <span class="queue-drop">{{ q.droppedCount }}</span>
          </div>
        </div>
      </el-card>

      <el-card shadow="never" class="panel-card">
        <template #header>
          <div class="panel-head">
            <span>槽位扩缩容</span>
            <span class="panel-sub">自动在 Dify 创建 App 并按序号管理</span>
          </div>
        </template>
        <div class="quick-actions">
          <div class="action-row">
            <span class="action-label">快速增加：</span>
            <el-button type="primary" @click="handleBatchCreate(1)">+1</el-button>
            <el-button type="primary" @click="handleBatchCreate(5)">+5</el-button>
            <el-button type="primary" @click="handleBatchCreate(10)">+10</el-button>
          </div>
          <div class="action-row">
            <span class="action-label">快速删除：</span>
            <el-button type="danger" plain @click="handleBatchRemove(1)">-1</el-button>
            <el-button type="danger" plain @click="handleBatchRemove(5)">-5</el-button>
            <el-button type="danger" plain @click="handleBatchRemove(10)">-10</el-button>
          </div>
          <div class="action-tip">* 删除从最新创建的槽位开始，仅删除 Idle 状态的槽位</div>
        </div>
        <el-divider />
        <el-form label-position="top" class="manual-form">
          <el-form-item label="手动添加已有 App ID">
            <el-input v-model="createForm.appId" placeholder="输入 Dify App ID" style="width: 300px" />
            <el-select v-model="createForm.appMode" style="width: 140px; margin-left: 8px">
              <el-option label="workflow" value="workflow" />
              <el-option label="advanced-chat" value="advanced-chat" />
            </el-select>
            <el-button type="primary" @click="handleCreateSlot" style="margin-left: 8px">添加</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </section>

    <el-card class="block-card" shadow="never">
      <template #header>
        <div class="panel-head">
          <span>槽位明细</span>
          <span class="panel-sub">状态、占用者、锁定时间、人工干预</span>
        </div>
      </template>
      <el-table :data="slots" border stripe>
        <el-table-column prop="appId" label="App ID" min-width="220" />
        <el-table-column prop="name" label="名称" min-width="160" />
        <el-table-column prop="appMode" label="模式" width="140" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <span class="status-pill" :class="row.status === 'busy' ? 'is-busy' : 'is-idle'">
              <i></i>{{ row.status.toUpperCase() }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="占用用户" min-width="220">
          <template #default="{ row }">{{ formatUserName(row.lockedByUserId) }}</template>
        </el-table-column>
        <el-table-column label="锁定时间" min-width="200">
          <template #default="{ row }">{{ formatLockTime(row.lockedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="270" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="warning" plain :disabled="row.status !== 'busy'" @click="handleForceRelease(row.appId)">强制释放</el-button>
            <el-button size="small" type="danger" plain :disabled="row.status !== 'idle'" @click="handleRemove(row.appId)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="block-card" shadow="never">
      <template #header>
        <div class="panel-head">
          <span>最近运维审计</span>
          <span class="panel-sub">增删槽位、强制释放、回收记录</span>
        </div>
      </template>
      <el-table :data="audits" border stripe>
        <el-table-column prop="createdAt" label="时间" min-width="180" />
        <el-table-column prop="action" label="动作" width="140" />
        <el-table-column prop="appMode" label="模式" width="140" />
        <el-table-column label="App ID" min-width="240">
          <template #default="{ row }">{{ row.appId || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作者" min-width="220">
          <template #default="{ row }">{{ formatUserName(row.operatorUserId) }}</template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="180" />
      </el-table>
    </el-card>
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
    const all = [...(first?.list ?? [])]
    const total = first?.total ?? all.length
    const pageSize = 500
    const totalPages = Math.max(1, Math.ceil(total / pageSize))
    for (let p = 2; p <= totalPages; p++) {
      const res = await userApi.listUsers({ page: p, size: pageSize })
      all.push(...(res?.list ?? []))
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
  padding: 18px;
  background: #f4f6f9;
}

.monitor-hero {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  border: 1px solid #e5e9f0;
  border-left: 4px solid #0f172a;
  border-radius: 12px;
  padding: 16px 18px;
  background: linear-gradient(180deg, #ffffff 0%, #f8fafc 100%);
  margin-bottom: 12px;
}

.monitor-hero h2 {
  margin: 0;
  font-size: 20px;
  color: #0f172a;
}

.monitor-hero p {
  margin: 6px 0 0;
  color: #475569;
  font-size: 13px;
}

.hero-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}

.kpi-card {
  border: 1px solid #e5e9f0;
  border-radius: 10px;
  background: #fff;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.kpi-label {
  color: #64748b;
  font-size: 12px;
}

.kpi-value {
  font-size: 28px;
  line-height: 1;
  color: #0f172a;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.load-chip {
  margin-top: 6px;
  width: fit-content;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
}

.load-chip.is-normal {
  color: #0f5132;
  background: #d1fae5;
}

.load-chip.is-warning {
  color: #7c2d12;
  background: #ffedd5;
}

.load-chip.is-danger {
  color: #7f1d1d;
  background: #fee2e2;
}

.panel-grid {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 12px;
}

.panel-card,
.block-card {
  border: 1px solid #e5e9f0;
}

.block-card {
  margin-top: 12px;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.panel-sub {
  color: #94a3b8;
  font-size: 12px;
}

.queue-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 0;
  border-bottom: 1px dashed #e2e8f0;
}

.queue-row:last-child {
  border-bottom: none;
}

.queue-mode {
  color: #0f172a;
  font-size: 14px;
  font-weight: 600;
}

.queue-meta {
  color: #64748b;
  font-size: 12px;
}

.quick-actions {
  padding: 8px 0;
}

.action-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.action-label {
  font-weight: 600;
  color: #0f172a;
  width: 80px;
  font-size: 14px;
}

.action-tip {
  color: #94a3b8;
  font-size: 12px;
  margin-top: 8px;
}

.manual-form {
  margin-top: 12px;
}

.queue-values {
  font-variant-numeric: tabular-nums;
}

.queue-num {
  color: #0f172a;
  font-size: 20px;
  font-weight: 700;
}

.queue-sep {
  margin: 0 6px;
  color: #94a3b8;
}

.queue-drop {
  color: #b45309;
  font-size: 16px;
  font-weight: 600;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 999px;
  padding: 2px 10px;
  font-size: 12px;
  font-weight: 600;
}

.status-pill i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

.status-pill.is-idle {
  background: #dcfce7;
  color: #166534;
}

.status-pill.is-idle i {
  background: #16a34a;
}

.status-pill.is-busy {
  background: #fef3c7;
  color: #92400e;
}

.status-pill.is-busy i {
  background: #f59e0b;
}

@media (max-width: 1200px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .panel-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .monitor-hero {
    flex-direction: column;
    align-items: flex-start;
  }
  .hero-actions {
    width: 100%;
    flex-wrap: wrap;
  }
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>
