<template>
  <div class="nc-panel">
    <!-- header -->
    <div class="nc-header">
      <div class="nc-header-left">
        <el-icon class="nc-header-icon"><Bell /></el-icon>
        <span class="nc-title">通知中心</span>
      </div>
      <span v-if="pendingCount" class="nc-badge">{{ pendingCount }} 待处理</span>
    </div>

    <!-- tabs -->
    <el-tabs v-model="activeTab" class="nc-tabs">
      <el-tab-pane name="personal" label="我的通知">
        <div v-if="failed" class="nc-empty">
          <span>暂时无法读取收件箱</span>
          <el-button size="small" @click="emit('refresh', page)">重试</el-button>
        </div>
        <div v-else-if="!inbox" class="nc-empty" role="status">正在读取通知…</div>
        <div v-else-if="!inbox.notices.total" class="nc-empty">暂无个人通知</div>
        <template v-else>
          <div class="nc-list">
            <button v-for="item in inbox.notices.items" :key="item.noticeId" class="nc-item" type="button"
              @click="emit('select', item)">
              <span class="nc-item-dot" :class="{ 'nc-item-dot--system': !item.seen }"></span>
              <el-icon class="nc-item-icon"><Bell /></el-icon>
              <span class="nc-item-body">
                <span class="nc-item-title">{{ noticeTitle(item) }}</span>
                <span class="nc-item-desc">{{ item.submittedRunId ? '答卷' : '运行记录' }} {{ (item.submittedRunId ?? item.traceId)?.slice(0, 8) }}</span>
                <time class="nc-item-time" :datetime="item.occurredAt">{{ relativeTime(item.occurredAt) }}</time>
              </span>
              <span class="nc-item-right">
                <span v-if="!item.seen" class="nc-item-time">未读</span>
                <span class="nc-item-action">{{ item.submittedRunId ? '查看答卷' : '查看轨迹' }}</span>
              </span>
            </button>
          </div>
          <el-pagination v-if="inbox.notices.total > inbox.notices.pageSize" small
            layout="prev, pager, next" :pager-count="5" :current-page="page"
            :page-size="inbox.notices.pageSize" :total="inbox.notices.total"
            @current-change="emit('refresh', $event)" />
        </template>
      </el-tab-pane>
      <el-tab-pane name="pending">
        <template #label>
          <span class="nc-tab-label">
            待处理
            <span v-if="pendingCount" class="nc-tab-dot"></span>
          </span>
        </template>
        <div class="nc-list">
          <template v-if="pendingItems.length === 0">
            <div class="nc-empty">
              <el-icon class="nc-empty-icon"><CircleCheck /></el-icon>
              <span>暂无待处理事项</span>
            </div>
          </template>
          <button
            v-for="item in pendingItems"
            :key="item.id"
            class="nc-item"
            type="button"
            @click="handleAction(item)"
          >
            <span class="nc-item-dot" :class="dotClass(item)"></span>
            <el-icon class="nc-item-icon" :class="statusClass(item)"><component :is="item.icon" /></el-icon>
            <div class="nc-item-body">
              <span class="nc-item-title">{{ item.title }}</span>
              <span class="nc-item-desc">{{ item.description }}</span>
              <span class="nc-item-time" v-if="item.timestamp">{{ relativeTime(item.timestamp) }}</span>
            </div>
            <div class="nc-item-right">
              <el-tag v-if="item.status" :type="tagType(item)" size="small" round effect="plain">
                {{ statusLabel(item) }}
              </el-tag>
              <span v-if="item.actionLabel" class="nc-item-action">{{ item.actionLabel }}<el-icon class="nc-arrow"><ArrowRight /></el-icon></span>
            </div>
          </button>
        </div>
      </el-tab-pane>

      <el-tab-pane name="dynamic">
        <template #label>
          <span class="nc-tab-label">运行动态</span>
        </template>
        <div class="nc-list">
          <template v-if="dynamicItems.length === 0">
            <div class="nc-empty">
              <el-icon class="nc-empty-icon"><Histogram /></el-icon>
              <span>暂无运行动态</span>
            </div>
          </template>
          <div
            v-for="item in dynamicItems"
            :key="item.id"
            class="nc-item nc-item--static"
          >
            <span class="nc-item-dot" :class="dotClass(item)"></span>
            <el-icon class="nc-item-icon" :class="statusClass(item)"><component :is="item.icon" /></el-icon>
            <div class="nc-item-body">
              <span class="nc-item-title">{{ item.title }}</span>
              <span class="nc-item-desc">{{ item.description }}</span>
              <span class="nc-item-time" v-if="item.timestamp">{{ relativeTime(item.timestamp) }}</span>
            </div>
            <div class="nc-item-right">
              <el-tag v-if="item.status" :type="tagType(item)" size="small" round effect="plain">
                {{ statusLabel(item) }}
              </el-tag>
            </div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane name="system">
        <template #label>
          <span class="nc-tab-label">系统消息</span>
        </template>
        <div class="nc-list">
          <template v-if="systemItems.length === 0">
            <div class="nc-empty">
              <el-icon class="nc-empty-icon"><InfoFilled /></el-icon>
              <span>暂无系统消息</span>
            </div>
          </template>
          <div
            v-for="item in systemItems"
            :key="item.id"
            class="nc-item nc-item--static"
          >
            <span class="nc-item-dot nc-item-dot--system"></span>
            <el-icon class="nc-item-icon nc-item-icon--system"><component :is="item.icon" /></el-icon>
            <div class="nc-item-body">
              <span class="nc-item-title">{{ item.title }}</span>
              <span class="nc-item-desc">{{ item.description }}</span>
              <span class="nc-item-time" v-if="item.timestamp">{{ relativeTime(item.timestamp) }}</span>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Bell, CircleCheck, Histogram, InfoFilled, ArrowRight } from '@element-plus/icons-vue'
import { noticeTitle, type InboxPage, type RunNotice } from '@/api/runInbox'
import type { NotificationItem } from '@/composables/useNotifications'
import { relativeTime } from '@/stores/appStore'

const props = defineProps<{
  notifications: NotificationItem[]
  inbox?: InboxPage
  failed: boolean
  page: number
}>()

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'refresh', page: number): void
  (e: 'select', item: RunNotice): void
}>()

const router = useRouter()
const activeTab = ref('personal')

const pendingItems = computed(() => props.notifications.filter(n => n.group === 'pending'))
const dynamicItems = computed(() => props.notifications.filter(n => n.group === 'dynamic'))
const systemItems = computed(() => props.notifications.filter(n => n.group === 'system'))

const pendingCount = computed(() => pendingItems.value.length)

function statusLabel(item: NotificationItem) {
  const map: Record<string, string> = { fail: '失败', pending: '待处理', success: '成功', system: '系统' }
  return map[item.status || ''] || ''
}

function tagType(item: NotificationItem) {
  const map = { fail: 'danger', pending: 'warning', success: 'success', system: 'info' } as const
  return map[item.status || 'system']
}

function statusClass(item: NotificationItem) {
  const map: Record<string, string> = { fail: 'nc-icon--fail', pending: 'nc-icon--pending', success: 'nc-icon--success' }
  return map[item.status || ''] || ''
}

function dotClass(item: NotificationItem) {
  const map: Record<string, string> = { fail: 'nc-dot--fail', pending: 'nc-dot--pending', success: 'nc-dot--success' }
  return map[item.status || ''] || ''
}

function handleAction(item: NotificationItem) {
  if (item.actionRoute) {
    router.push(item.actionRoute)
    emit('close')
  }
}

</script>

<style scoped>
.nc-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

/* ---- header ---- */
.nc-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 2px 4px 10px;
}

.nc-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.nc-header-icon {
  font-size: 18px;
  color: var(--topbar-accent);
}

.nc-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
  letter-spacing: -0.01em;
}

.nc-badge {
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: var(--el-color-danger);
  border-radius: 999px;
  line-height: 1.4;
  letter-spacing: 0.01em;
}

/* ---- tabs ---- */
.nc-tabs {
  margin: 0 -8px;
}

.nc-tabs :deep(.el-tabs__header) {
  margin-bottom: 2px;
  padding: 0 4px;
}

.nc-tabs :deep(.el-tabs__nav-wrap::after) {
  height: 1px;
  background: var(--panel-border);
}

.nc-tabs :deep(.el-tabs__item) {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color-secondary);
  padding: 0 14px;
  height: 36px;
  line-height: 36px;
  transition: color 0.2s;
}

.nc-tabs :deep(.el-tabs__item.is-active) {
  color: var(--text-color);
  font-weight: 600;
}

.nc-tabs :deep(.el-tabs__active-bar) {
  height: 2px;
  border-radius: 1px;
  background: var(--el-color-primary);
}

.nc-tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.nc-tab-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--el-color-danger);
}

.nc-tabs :deep(.el-tabs__content) {
  padding: 4px 0 0;
}

/* ---- list ---- */
.nc-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: 340px;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 4px 6px 4px 0;
  scrollbar-gutter: stable;
}

/* ---- empty ---- */
.nc-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 32px 8px;
  color: var(--placeholder-color);
  font-size: 13px;
}

.nc-empty-icon {
  font-size: 32px;
  color: var(--panel-border);
}

/* ---- item ---- */
.nc-item {
  position: relative;
  display: grid;
  grid-template-columns: 4px 32px minmax(0, 1fr) minmax(58px, max-content);
  gap: 0 8px;
  align-items: start;
  width: 100%;
  box-sizing: border-box;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--text-color);
  padding: 10px 8px;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  transition: background 0.15s ease, transform 0.15s ease;
}

.nc-item:hover {
  background: var(--panel-hover);
}

.nc-item--static {
  cursor: default;
}

/* ---- left accent dot ---- */
.nc-item-dot {
  grid-row: 1 / -1;
  width: 4px;
  height: 100%;
  border-radius: 2px;
  background: var(--panel-border);
  align-self: stretch;
  min-height: 32px;
}

.nc-dot--fail    { background: var(--status-fail-color); }
.nc-dot--pending { background: var(--el-color-warning); }
.nc-dot--success { background: var(--status-success-color); }
.nc-item-dot--system { background: var(--el-color-primary); }

/* ---- icon ---- */
.nc-item-icon {
  grid-row: 1 / -1;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  font-size: 16px;
  border-radius: 8px;
  color: var(--topbar-muted);
  background: var(--panel-bg);
  align-self: center;
  transition: background 0.15s, color 0.15s;
}

.nc-item:hover .nc-item-icon {
  background: var(--panel-surface);
}

.nc-icon--fail {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
}

.nc-icon--pending {
  color: var(--el-color-warning);
  background: rgba(255, 153, 0, 0.1);
}

.nc-icon--success {
  color: var(--status-success-color);
  background: var(--status-success-bg);
}

.nc-item-icon--system {
  color: var(--el-color-primary);
  background: var(--primary-light);
}

/* ---- body ---- */
.nc-item-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  padding-top: 1px;
}

.nc-item-title {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.3;
}

.nc-item-desc {
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.nc-item-time {
  font-size: 11px;
  color: var(--placeholder-color);
  margin-top: 1px;
}

/* ---- right zone ---- */
.nc-item-right {
  grid-column: 4;
  grid-row: 1 / -1;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  justify-content: center;
  gap: 4px;
  min-width: 58px;
  max-width: 88px;
  justify-self: end;
  flex-shrink: 0;
}

.nc-item-right :deep(.el-tag) {
  max-width: 100%;
  flex-shrink: 0;
}

.nc-item-action {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  color: var(--topbar-accent);
  font-weight: 600;
  white-space: nowrap;
  transition: gap 0.15s;
}

.nc-item:hover .nc-item-action {
  gap: 4px;
}

.nc-arrow {
  font-size: 12px;
}

/* ---- subtle entrance ---- */
@keyframes nc-fade-in {
  from { opacity: 0; transform: translateY(4px); }
  to   { opacity: 1; transform: translateY(0); }
}

.nc-item {
  animation: nc-fade-in 0.25s ease both;
}

.nc-item:nth-child(1) { animation-delay: 0.00s; }
.nc-item:nth-child(2) { animation-delay: 0.04s; }
.nc-item:nth-child(3) { animation-delay: 0.08s; }
.nc-item:nth-child(4) { animation-delay: 0.12s; }
.nc-item:nth-child(5) { animation-delay: 0.16s; }
.nc-item:nth-child(6) { animation-delay: 0.20s; }
.nc-item:nth-child(7) { animation-delay: 0.24s; }
.nc-item:nth-child(8) { animation-delay: 0.28s; }
</style>
