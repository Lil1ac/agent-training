<template>
  <div class="nc-panel">
    <!-- header -->
    <div class="nc-header">
      <span class="nc-title">通知中心</span>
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
            :class="{ 'nc-item--static': !item.actionRoute }"
            :disabled="!item.actionRoute"
            :key="item.id"
            class="nc-item"
            type="button"
            @click="handleAction(item)"
          >
            <el-icon class="nc-item-icon" :class="statusClass(item)"><component :is="noticeIcons[item.icon] ?? InfoFilled" /></el-icon>
            <div class="nc-item-body">
              <span class="nc-item-title">{{ item.title }}</span>
              <span class="nc-item-desc">{{ item.description }}</span>
              <span class="nc-item-time" v-if="item.timestamp">{{ relativeTime(item.timestamp) }}</span>
            </div>
            <div class="nc-item-right">
              <el-tag v-if="item.status" :type="tagType(item)" size="small" effect="plain">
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
            <el-icon class="nc-item-icon" :class="statusClass(item)"><component :is="noticeIcons[item.icon] ?? InfoFilled" /></el-icon>
            <div class="nc-item-body">
              <span class="nc-item-title">{{ item.title }}</span>
              <span class="nc-item-desc">{{ item.description }}</span>
              <span class="nc-item-time" v-if="item.timestamp">{{ relativeTime(item.timestamp) }}</span>
            </div>
            <div class="nc-item-right">
              <el-tag v-if="item.status" :type="tagType(item)" size="small" effect="plain">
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
            <el-icon class="nc-item-icon nc-item-icon--system"><component :is="noticeIcons[item.icon] ?? InfoFilled" /></el-icon>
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
import { Bell, CircleCheck, Histogram, InfoFilled, ArrowRight, CircleCheckFilled, CircleCloseFilled, Lock, TrendCharts, Warning, WarningFilled } from '@element-plus/icons-vue'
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

// 消息中的图标名是字符串，需映射到本地组件，不能直接作为 HTML 标签渲染。
const noticeIcons: Record<string, typeof InfoFilled> = {
  CircleCheckFilled, CircleCloseFilled, Lock, TrendCharts, Warning, WarningFilled, InfoFilled
}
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

.nc-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
  letter-spacing: -0.01em;
}

.nc-badge {
  display: inline-flex;
  align-items: center;
  padding: 3px 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--student-warning);
  background: var(--admin-warning-soft);
  border-radius: 4px;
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
  padding: 0 8px;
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
  overscroll-behavior: contain;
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
  grid-template-columns: 32px minmax(0, 1fr) auto;
  gap: 0 8px;
  align-items: center;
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
  transition: background 0.15s ease;
}
.nc-item + .nc-item { border-top: 1px solid var(--portal-line); }
.nc-item--static { cursor: default; }
.nc-item-body:last-child { grid-column: 2 / -1; }
@media (hover: hover) {
  button.nc-item:enabled:hover { background: var(--panel-hover); }
}

/* ---- icon ---- */
.nc-item-icon {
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


.nc-icon--fail {
  color: var(--status-fail-color);
  background: var(--status-fail-bg);
}

.nc-icon--pending {
  color: var(--el-color-warning);
  background: var(--admin-warning-soft);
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
  overflow-wrap: anywhere;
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
  font-size: 12px;
  color: var(--placeholder-color);
  margin-top: 1px;
}

/* ---- right zone ---- */
.nc-item-right {
  grid-column: 3;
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

.nc-arrow { font-size: 12px; }
</style>
