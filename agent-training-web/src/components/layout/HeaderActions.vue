<template>
  <div class="header-actions">
    <!-- Search: opens command palette -->
    <button v-if="showActions" type="button" aria-label="搜索页面和任务" class="search-bar" @click="commandPalette.open()">
      <el-icon><Search /></el-icon>
      <span class="search-placeholder">搜索页面和任务</span>
      <kbd class="search-kbd">Ctrl+K</kbd>
    </button>

    <ThemeMenu v-if="!showActions" />
    <!-- Notifications -->
    <el-popover
      v-model:visible="noticeOpen"
      :hide-after="0"
      placement="bottom-end"
      trigger="click"
      popper-class="header-action-popper"
      :width="340"
    >
      <template #reference>
        <button class="icon-action" type="button" aria-label="查看通知" title="查看通知" :aria-expanded="noticeOpen">
          <el-badge :value="unreadCount" :hidden="unreadCount === 0" :max="99">
            <el-icon><Bell /></el-icon>
          </el-badge>
        </button>
      </template>
      <NotificationCenter
        :notifications="notifications"
        :inbox="inbox"
        :failed="inboxFailed"
        :page="page"
        @refresh="loadInbox"
        @select="openNotice"
        @close="noticeOpen = false"
      />
    </el-popover>

    <el-dialog v-model="studentOpen" title="我的答卷" width="min(460px, calc(100vw - 24px))" align-center append-to-body>
      <template v-if="selectedNotice">
        <EvaluationSummary v-if="selectedNotice.kind === 'RESULT_READY'" :result="result" :loading="loading"
          :failed="loadFailed" @refresh="refresh" />
        <p v-else class="submission-notice-title">{{ noticeTitle(selectedNotice) }}</p>
        <div class="submission-notice-footer">
          <small>交卷编号 <code>{{ selectedNotice.submittedRunId }}</code></small>
          <el-button v-if="selectedNotice.examId" link type="primary" @click="openPaper">查看测试</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- Settings -->
    <el-popover
      v-if="showActions"
      v-model:visible="settingsOpen"
      :hide-after="0"
      placement="bottom-end"
      trigger="click"
      popper-class="header-action-popper"
      :width="300"
    >
      <template #reference>
        <button class="icon-action" type="button" aria-label="打开设置" title="打开设置" :aria-expanded="settingsOpen">
          <el-icon><Setting /></el-icon>
        </button>
      </template>
      <SettingsMenu
        :audience="audience"
        @close="settingsOpen = false"
      />
    </el-popover>

    <!-- Command Palette (teleported via el-dialog) -->
    <CommandPalette
      v-if="showActions"
      ref="commandPaletteRef"
      :audience="audience"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { Bell, Search, Setting } from '@element-plus/icons-vue'
import { useNotifications } from '@/composables/useNotifications'
import { useRouter } from 'vue-router'
import useAuth from '@/composables/useAuth'
import { getInbox, getUnread, noticeTitle, readNotice, type InboxPage, type RunNotice } from '@/api/runInbox'
import NotificationCenter from './NotificationCenter.vue'
import { useEvaluationResult } from '@/components/workflow/composables/useEvaluationResult'
import labApi from '@/api/labApi'
import EvaluationSummary from '@/components/workflow/EvaluationSummary.vue'
import ThemeMenu from './ThemeMenu.vue'
import SettingsMenu from './SettingsMenu.vue'
import CommandPalette from './CommandPalette.vue'

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
}>()

const { user } = useAuth()
const router = useRouter()
const accountId = computed(() => {
  const account = user.value
  return account && ('id' in account ? account.id : account.userId)
})
const role = computed(() => user.value?.role?.toLowerCase())
const showActions = computed(() => props.audience === 'admin' && role.value === 'admin')
const summary = useNotifications()
const { notifications } = summary
const inbox = ref<InboxPage>()
const inboxFailed = ref(false)
const page = ref(1)
const noticeOpen = ref(false)
const unread = ref(0)
const unreadCount = computed(() => unread.value + (showActions.value ? summary.unreadCount.value : 0))
let requestId = 0
let timer: ReturnType<typeof setInterval>

async function loadInbox(next = page.value) {
  const current = ++requestId
  if (!accountId.value) return
  if (next !== page.value) inbox.value = undefined
  page.value = next
  inboxFailed.value = false
  try {
    // 铃铛关闭时只查本人的未读索引，打开面板后才读取分页内容。
    if (!noticeOpen.value) {
      const count = await getUnread()
      if (requestId === current) unread.value = count
      return
    }
    const result = await getInbox(next)
    if (requestId === current) {
      inbox.value = result
      unread.value = result.unread
    }
  } catch {
    if (requestId === current) inboxFailed.value = true
  }
}

const selectedNotice = ref<RunNotice>()
const studentOpen = ref(false)
const resultId = computed(() => studentOpen.value && selectedNotice.value?.kind === 'RESULT_READY'
  ? selectedNotice.value.submittedRunId ?? '' : '')
const { result, loading, loadFailed, refresh } = useEvaluationResult(resultId, labApi.getMySubmissionEvaluation)

function openPaper() {
  const examId = selectedNotice.value?.examId
  if (!examId) return
  studentOpen.value = false
  void router.push({ name: 'learning-exam', params: { examId } })
}

async function openNotice(item: RunNotice) {
  const owner = accountId.value
  if (!item.seen) {
    try { await readNotice(item.noticeId) } catch { return }
  }
  if (!owner || owner !== accountId.value) return
  noticeOpen.value = false
  void loadInbox()
  if (item.submittedRunId) {
    selectedNotice.value = item
    studentOpen.value = true
  } else if (item.traceId) {
    await router.push({ name: 'learning-execution-trace', query: { traceId: item.traceId } })
  }
}

function refreshSummary() {
  if (!accountId.value) return
  const summaryRole = props.audience === 'student' ? 'student' : role.value || ''
  void summary.fetchNotifications(accountId.value, summaryRole, showActions.value)
}

watch([accountId, role, () => props.audience], () => {
  // 先清理上一个账号的数据，再按当前工作区读取可见的摘要。
  noticeOpen.value = false
  inbox.value = undefined
  studentOpen.value = false
  selectedNotice.value = undefined
  unread.value = 0
  summary.reset([accountId.value, role.value, props.audience].join('/'))
  void loadInbox(1)
  if (showActions.value) refreshSummary()
}, { immediate: true })

const settingsOpen = ref(false)
const commandPaletteRef = ref<InstanceType<typeof CommandPalette> | null>(null)

const commandPalette = {
  open: () => commandPaletteRef.value?.open(),
  close: () => commandPaletteRef.value?.close(),
  toggle: () => commandPaletteRef.value?.toggle()
}

// Global Ctrl+K shortcut (admin only)
function onGlobalKeydown(e: KeyboardEvent) {
  if (showActions.value && (e.ctrlKey || e.metaKey) && e.key === 'k') {
    e.preventDefault()
    // 先关闭页头菜单，避免延迟收起时将输入焦点还给原按钮。
    settingsOpen.value = false
    noticeOpen.value = false
    commandPalette.toggle()
  }
}

onMounted(() => {
  document.addEventListener('keydown', onGlobalKeydown)
  timer = setInterval(() => {
    if (!document.hidden) void loadInbox()
  }, 30000)
})

onUnmounted(() => {
  requestId++
  clearInterval(timer)
  document.removeEventListener('keydown', onGlobalKeydown)
})

watch(noticeOpen, open => {
  if (open) {
    void loadInbox(1)
    refreshSummary()
  }
  else summary.markAllSeen()
})
</script>

<style scoped>
.submission-notice-title {
  margin: 0;
  padding: 14px;
  border: 1px solid var(--exam-tint-border);
  border-radius: 10px;
  background: var(--exam-tint);
  color: var(--exam-accent);
  font-weight: 650;
}

.submission-notice-footer {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 14px;
  color: var(--text-color-secondary);
}

.submission-notice-footer code {
  overflow-wrap: anywhere;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

/* ---- search bar ---- */
.search-bar {
  display: flex;
  align-items: center;
  width: min(240px, 27vw);
  min-width: 180px;
  padding: 8px 12px;
  height: 34px;
  margin-right: 8px;
  font-family: var(--font-body);
  border: 1px solid var(--topbar-border);
  border-radius: var(--el-border-radius-base);
  background: var(--student-shell-bg);
  color: var(--topbar-muted);
  transition: border-color 0.2s ease, background-color 0.2s ease;
  cursor: pointer;
  gap: 8px;
}

@media (hover: hover) {
  .search-bar:hover {
    border-color: var(--topbar-accent);
    background: var(--topbar-control-active-bg);
  }
}

.search-placeholder {
  flex: 1;
  min-width: 0;
  text-align: left;
  font-size: 13px;
  color: var(--student-muted);
}

.search-kbd {
  flex-shrink: 0;
  padding: 2px 6px;
  font-size: 11px;
  border: 1px solid var(--topbar-border);
  border-radius: 4px;
  color: var(--topbar-muted);
  background: var(--panel-bg);
  font-family: inherit;
}

/* ---- icon buttons ---- */
.icon-action {
  position: relative;
  width: 38px;
  height: 38px;
  font-size: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid transparent;
  border-radius: var(--el-border-radius-base);
  background: transparent;
  color: var(--topbar-muted);
  cursor: pointer;
  transition: color 0.2s ease, background-color 0.2s ease, border-color 0.2s ease;
}

.icon-action :deep(.el-badge) { display: inline-flex; }
.icon-action :deep(.el-badge__content) {
  top: -1px;
  right: 6px;
  box-sizing: border-box;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-color: var(--student-surface);
  background: var(--portal-notice);
  color: var(--brand-on-solid);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}
.icon-action[aria-expanded="true"] {
  color: var(--topbar-accent);
  background: var(--student-accent-soft);
}
@media (hover: hover) {
  .icon-action:hover { color: var(--topbar-accent); background: var(--student-accent-soft); }
}

/* ---- responsive ---- */
[data-density="compact"] .header-actions {
  gap: 8px;
}

[data-density="compact"] .search-bar {
  padding: 6px 10px;
  min-width: 150px;
}

[data-density="compact"] .icon-action {
  width: 32px;
  height: 32px;
}

@media (max-width: 760px) {
  .header-actions {
    gap: 2px;
  }

  .search-bar, [data-density="compact"] .search-bar {
    justify-content: center;
    width: 36px;
    min-width: 36px;
    height: 36px;
    padding: 0;
    margin: 0;
    font-size: 18px;
    border-color: transparent;
    background: transparent;
  }

  .search-placeholder, .search-kbd {
    display: none;
  }
}
</style>

<style>
.el-popover.el-popper.header-action-popper {
  overscroll-behavior: contain;
  max-width: calc(100vw - 16px);
  max-height: min(72dvh, 680px);
  overflow-y: auto;
  border-radius: var(--portal-radius);
  padding: 12px 14px;
  border: 1px solid var(--panel-border) !important;
  box-shadow: var(--portal-float-shadow);
}
</style>
