<template>
  <el-dialog
    :model-value="visible"
    @update:model-value="onVisibleChange"
    :show-close="false"
    class="command-palette-dialog"
    title="搜索页面和任务"
    :append-to-body="true"
    :close-on-click-modal="true"
    :close-on-press-escape="true"
    destroy-on-close
    width="min(560px, calc(100vw - 24px))"
  >
    <div class="cp-shell" @keydown="onKeydown">
      <!-- search input -->
      <div class="cp-input-wrap">
        <el-icon class="cp-input-icon"><Search /></el-icon>
        <input
          ref="inputRef"
          v-model="query"
          class="cp-input"
          type="text"
          aria-label="搜索页面和任务"
          :placeholder="placeholder"
          autocomplete="off"
          spellcheck="false"
          @input="onQueryChange"
        />
        <kbd class="cp-kbd">Esc</kbd>
      </div>

      <!-- loading -->
      <div v-if="loading" class="cp-status">搜索中…</div>

      <!-- default (no query) -->
      <div v-else-if="!query.trim()" class="cp-results">
        <div class="cp-section-label">最近访问</div>
        <div v-if="defaultRecent.length === 0" class="cp-empty-hint">暂无最近访问记录</div>
        <button
          v-for="(item, idx) in defaultRecent"
          :key="item.id"
          class="cp-item"
          :class="{ 'cp-item--active': idx === activeIndex }"
          type="button"
          @click="selectItem(item)"
          @mouseenter="activeIndex = idx"
        >
          <el-icon class="cp-item-icon"><component :is="resolveIcon(item.icon)" /></el-icon>
          <span class="cp-item-title">{{ item.title }}</span>
          <span class="cp-item-desc">{{ item.description }}</span>
          <span class="cp-item-enter">↵</span>
        </button>

        <div class="cp-section-label">常用入口</div>
        <button
          v-for="(item, idx) in defaultCommon"
          :key="item.id"
          class="cp-item"
          :class="{ 'cp-item--active': idx + defaultRecent.length === activeIndex }"
          type="button"
          @click="selectItem(item)"
          @mouseenter="activeIndex = idx + defaultRecent.length"
        >
          <el-icon class="cp-item-icon"><component :is="resolveIcon('Location')" /></el-icon>
          <span class="cp-item-title">{{ item.title }}</span>
          <span class="cp-item-desc">{{ item.description }}</span>
          <span class="cp-item-enter">↵</span>
        </button>
      </div>

      <!-- grouped results -->
      <div v-else-if="groupedResults.length > 0" class="cp-results">
        <template v-for="group in groupedResults" :key="group.label">
          <div class="cp-section-label">{{ group.label }}</div>
          <button
            v-for="item in group.items"
            :key="item.id"
            class="cp-item"
            :class="{ 'cp-item--active': isActive(item.id) }"
            type="button"
            @click="selectItem(item)"
            @mouseenter="setActive(item.id)"
          >
            <el-icon class="cp-item-icon"><component :is="resolveIcon(item.icon)" /></el-icon>
            <span class="cp-item-title">{{ item.title }}</span>
            <span class="cp-item-desc">{{ item.description }}</span>
            <span class="cp-item-enter">↵</span>
          </button>
        </template>
      </div>

      <!-- no results: suggestions -->
      <div v-else class="cp-results">
        <div class="cp-empty-state">没有直接匹配的结果</div>
        <div class="cp-section-label">建议搜索</div>
        <button
          v-for="(item, idx) in suggestions"
          :key="item.id"
          class="cp-item"
          :class="{ 'cp-item--active': idx === activeIndex }"
          type="button"
          @click="selectItem(item)"
          @mouseenter="activeIndex = idx"
        >
          <el-icon class="cp-item-icon"><Search /></el-icon>
          <span class="cp-item-title">{{ item.title }}</span>
          <span class="cp-item-desc">{{ item.description }}</span>
          <span class="cp-item-enter">↵</span>
        </button>
      </div>

      <!-- footer hint -->
      <div class="cp-footer">
        <span><kbd>↑↓</kbd> 导航</span>
        <span><kbd>↵</kbd> 选择</span>
        <span><kbd>Esc</kbd> 关闭</span>
      </div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, markRaw, nextTick, ref, watch } from 'vue'
import {
  Search, Location, Clock, HomeFilled, VideoPlay, TrendCharts,
  Edit, UserFilled, Collection, User
} from '@element-plus/icons-vue'
import { useCommandPalette, type CommandResult } from '@/composables/useCommandPalette'
import { useAppStore } from '@/stores/appStore'

const iconMap: Record<string, any> = {
  Search: markRaw(Search),
  Location: markRaw(Location),
  Clock: markRaw(Clock),
  HomeFilled: markRaw(HomeFilled),
  VideoPlay: markRaw(VideoPlay),
  TrendCharts: markRaw(TrendCharts),
  Edit: markRaw(Edit),
  UserFilled: markRaw(UserFilled),
  Collection: markRaw(Collection),
  User: markRaw(User)
}

function resolveIcon(name: string | undefined) {
  return iconMap[name || 'Location'] || iconMap.Location
}

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
}>()

const audience = computed(() => props.audience)
const {
  visible,
  query,
  activeIndex,
  loading,
  groupedResults,
  flatResults,
  open,
  close,
  toggle,
  selectItem,
  onKeydown,
  debouncedSearch
} = useCommandPalette(audience)

const appStore = useAppStore()
const inputRef = ref<HTMLInputElement | null>(null)

function onVisibleChange(val: boolean) {
  if (!val && visible.value) close()
}

// Expose open for parent
defineExpose({ open, close, toggle })

// Placeholder
const placeholder = computed(() =>
  audience.value === 'student'
    ? '搜索页面、任务、执行记录…'
    : '搜索页面、学生、任务、执行记录…'
)

// Default view
const defaultRecent = computed<CommandResult[]>(() => {
  const visits = appStore.recentVisits.slice(0, 5)
  return visits.map(({ title, route, icon }, index) => {
    const name = typeof route === 'object' && 'name' in route ? route.name : null
    return {
      id: name == null ? `recent_index_${index}` : `recent_${String(name)}`,
      title,
      description: '最近访问',
      category: 'page',
      icon: icon || 'Clock',
      route
    }
  })
})

const defaultCommon = computed<CommandResult[]>(() => {
  if (audience.value === 'student') {
    return [
      { id: 'com_student_dash', title: '实训首页', description: '查看学习计划', category: 'page', icon: 'HomeFilled', route: { name: 'learning-dashboard' } },
      { id: 'com_student_knowledge', title: '我的知识库', description: '管理个人文档', category: 'page', icon: 'Collection', route: { name: 'learning-knowledge' } },
      { id: 'com_student_trace', title: '我的执行记录', description: '查看历史运行', category: 'page', icon: 'VideoPlay', route: { name: 'learning-execution-trace' } },
      { id: 'com_student_stats', title: '我的统计', description: '练习数据分析', category: 'page', icon: 'TrendCharts', route: { name: 'learning-my-statistics' } }
    ]
  }
  if (audience.value === 'admin') {
    return [
      { id: 'com_admin_overview', title: '管理概览', description: '管理端入口', category: 'page', icon: 'HomeFilled', route: { name: 'admin-overview' } },
      { id: 'com_admin_users', title: '用户管理', description: '维护账号和角色', category: 'page', icon: 'User', route: { name: 'admin-users' } },
      { id: 'com_admin_tasks', title: '任务数据', description: '维护任务仓库', category: 'page', icon: 'Collection', route: { name: 'admin-tasks' } },
      { id: 'com_admin_audit', title: '审计日志', description: '查看操作记录', category: 'page', icon: 'Location', route: { name: 'admin-audit' } }
    ]
  }
  return [
    { id: 'com_teacher_dash', title: '教师工作台', description: '教学概览', category: 'page', icon: 'HomeFilled', route: { name: 'workspace-dashboard' } },
    { id: 'com_teacher_task', title: '任务配置', description: '管理任务和协议', category: 'page', icon: 'Edit', route: { name: 'workspace-task-manage' } },
    { id: 'com_teacher_exec', title: '执行记录', description: '筛选和导出报表', category: 'page', icon: 'VideoPlay', route: { name: 'workspace-execution-manage' } },
    { id: 'com_teacher_progress', title: '学生进度', description: '完成率和卡点', category: 'page', icon: 'UserFilled', route: { name: 'workspace-student-task-progress' } }
  ]
})

// Suggestions when no results
const suggestions = computed<CommandResult[]>(() => [
  { id: 'sug_exec', title: '搜索执行记录', description: `在记录中搜索 "${query.value}"`, category: 'action', icon: 'Search', route: audience.value === 'student' ? { name: 'learning-execution-trace' } : { name: 'workspace-execution-manage', query: { keyword: query.value } } },
  ...(audience.value !== 'student' ? [{ id: 'sug_user', title: '搜索用户', description: `在用户列表中搜索 "${query.value}"`, category: 'action' as const, icon: 'User', route: { name: 'workspace-user-manage', query: { keyword: query.value } } }] : []),
  { id: 'sug_task', title: '搜索任务', description: `在任务中搜索 "${query.value}"`, category: 'action' as const, icon: 'Collection', route: audience.value === 'student' ? { name: 'learning-dashboard' } : { name: 'workspace-task-manage', query: { keyword: query.value } } }
])

function isActive(id: string) {
  return flatResults.value[activeIndex.value]?.id === id
}

function setActive(id: string) {
  const idx = flatResults.value.findIndex(r => r.id === id)
  if (idx >= 0) activeIndex.value = idx
}

function onQueryChange() {
  debouncedSearch(query.value)
}

// Auto-focus input when visible
watch(visible, async (v) => {
  if (v) {
    await nextTick()
    inputRef.value?.focus()
  }
})
</script>

<style scoped>
.cp-shell {
  display: flex;
  flex-direction: column;
  max-height: 60vh;
}

.cp-input-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  margin-bottom: 10px;
  border: 1px solid var(--topbar-border);
  border-radius: 10px;
  background: var(--topbar-control-bg);
}

.cp-input-wrap:focus-within {
  border-color: var(--topbar-accent);
  background: var(--topbar-control-active-bg);
  box-shadow: 0 0 0 3px var(--portal-focus);
}

.cp-input-icon {
  color: var(--topbar-muted);
  flex-shrink: 0;
}

.cp-input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--topbar-text);
  font-size: 15px;
  font-family: inherit;
}

.cp-input::placeholder {
  color: var(--placeholder-color);
}

.cp-kbd {
  flex-shrink: 0;
  padding: 2px 6px;
  font-size: 11px;
  border: 1px solid var(--topbar-border);
  border-radius: 4px;
  color: var(--topbar-muted);
  background: var(--panel-bg);
  font-family: inherit;
}

.cp-status {
  padding: 16px 8px;
  color: var(--text-color-secondary);
  text-align: center;
  font-size: 13px;
}

.cp-results {
  overflow-y: auto;
  max-height: 42vh;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.cp-section-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-color-secondary);
  padding: 10px 8px 4px;
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.cp-section-label:first-child {
  padding-top: 2px;
}

.cp-empty-hint {
  padding: 8px;
  color: var(--placeholder-color);
  font-size: 13px;
}

.cp-empty-state {
  padding: 18px 8px;
  color: var(--placeholder-color);
  text-align: center;
  font-size: 14px;
}

.cp-item {
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) 18px;
  grid-template-rows: auto auto;
  gap: 3px 10px;
  align-items: center;
  width: 100%;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-color);
  padding: 8px 10px;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
}

.cp-item:hover,
.cp-item--active {
  background: var(--student-accent-soft);
}

.cp-item-icon {
  grid-area: 1 / 1 / 3 / 2;
  width: 34px;
  height: 34px;
  color: var(--topbar-muted);
  background: var(--student-shell-bg);
  border-radius: 9px;
  font-size: 17px;
}

.cp-item--active .cp-item-icon {
  color: var(--topbar-accent);
  background: var(--student-surface);
}

.cp-item-title, .cp-item-desc {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cp-item-title {
  font-size: 14px;
  font-weight: 600;
  grid-column: 2;
}

.cp-item-desc {
  font-size: 12px;
  color: var(--text-color-secondary);
  grid-column: 2;
}

.cp-item-enter {
  grid-area: 1 / 3 / 3 / 4;
  font-size: 16px;
  color: var(--placeholder-color);
}

.cp-item--active .cp-item-enter {
  color: var(--topbar-accent);
}

.cp-footer {
  display: flex;
  gap: 16px;
  padding: 10px 8px 0;
  font-size: 11px;
  color: var(--text-color-secondary);
  border-top: 1px solid var(--topbar-border);
  margin-top: 8px;
}

.cp-footer kbd {
  padding: 1px 5px;
  border: 1px solid var(--topbar-border);
  border-radius: 3px;
  font-size: 10px;
  font-family: inherit;
}
@media (max-width: 600px) {
  .cp-footer, .cp-kbd, .cp-item-enter { display: none; }
  .cp-item { grid-template-columns: 34px minmax(0, 1fr); }
  .cp-results { max-height: 52dvh; }
}
</style>

<style>
.el-dialog.command-palette-dialog {
  overflow: hidden;
  --el-dialog-padding-primary: 18px;
}
.command-palette-dialog .el-dialog__header { display: none; }
</style>
