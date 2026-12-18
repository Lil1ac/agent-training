<template>
  <el-dialog
    :model-value="visible"
    @update:model-value="onVisibleChange"
    @focus.self="focusInput"
    @opened="focusInput"
    :show-close="false"
    class="command-palette-dialog"
    title="搜索页面和任务"
    :append-to-body="true"
    :close-on-click-modal="true"
    :close-on-press-escape="true"
    destroy-on-close
    width="min(560px, calc(100vw - 24px))"
  >
    <div class="cp-shell">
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
          @keydown="onInputKeydown"
        />
        <button class="cp-dismiss" type="button" aria-label="关闭搜索" @click="close">
          <el-icon><Close /></el-icon>
        </button>
      </div>

      <div v-if="groupedResults.length" ref="listRef" class="cp-results">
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
            @focus="setActive(item.id)"
          >
            <el-icon class="cp-item-icon"><component :is="resolveIcon(item.icon)" /></el-icon>
            <span class="cp-item-title">{{ item.title }}</span>
            <span v-if="item.description" class="cp-item-desc">{{ item.description }}</span>
            <el-icon class="cp-item-enter"><Right /></el-icon>
          </button>
        </template>
      </div>
      <div v-if="loading" class="cp-status" role="status">搜索中…</div>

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
import { computed, markRaw, nextTick, ref } from 'vue'
import {
  Search, Location, Clock, HomeFilled, VideoPlay, TrendCharts,
  Edit, UserFilled, Collection, User, Close, Right, Refresh, Delete, Switch
} from '@element-plus/icons-vue'
import { useCommandPalette } from '@/composables/useCommandPalette'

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
  Refresh: markRaw(Refresh),
  Delete: markRaw(Delete),
  Switch: markRaw(Switch),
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

const listRef = ref<HTMLElement>()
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

async function onInputKeydown(event: KeyboardEvent) {
  onKeydown(event)
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    await nextTick()
    listRef.value?.querySelector('.cp-item--active')?.scrollIntoView({ block: 'nearest' })
  }
}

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

// 弹窗先聚焦容器。进入动画结束时再核对一次，避免上一浮层归还焦点时中断输入。
// 用户用 Tab 选中列表或关闭按钮后，不再抢回焦点。
function focusInput() {
  const input = inputRef.value
  if (visible.value && input && !input.closest('.cp-shell')?.contains(document.activeElement)) {
    input.focus({ preventScroll: true })
  }
}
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
  padding: 6px 8px 6px 14px;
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

.cp-dismiss {
  display: grid;
  place-items: center;
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: var(--el-border-radius-base);
  background: transparent;
  border: 0;
  font-size: 17px;
  color: var(--student-muted);
  cursor: pointer;
}
@media (hover: hover) {
  .cp-dismiss:hover { color: var(--student-text); background: var(--student-hover); }
}

.cp-status {
  padding: 16px 8px;
  color: var(--text-color-secondary);
  text-align: center;
  font-size: 13px;
}

.cp-results {
  overflow-y: auto;
  overscroll-behavior: contain;
  max-height: 42vh;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.cp-section-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
  padding: 10px 8px 4px;
}

.cp-section-label:first-child {
  padding-top: 2px;
}

.cp-item {
  display: grid;
  grid-template-columns: 24px minmax(0, 1fr) 18px;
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

.cp-item--active {
  background: var(--student-accent-soft);
}

.cp-item-icon {
  grid-area: 1 / 1 / 3 / 2;
  width: 24px;
  height: 28px;
  color: var(--topbar-muted);
  font-size: 17px;
}

.cp-item--active .cp-item-icon {
  color: var(--topbar-accent);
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

.cp-item-title:has(+ .cp-item-enter) { grid-row: 1 / -1; }
.cp-item-enter { visibility: hidden; }
.cp-item--active .cp-item-enter {
  visibility: visible;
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
  .cp-footer, .cp-item-enter { display: none; }
  .cp-item { grid-template-columns: 24px minmax(0, 1fr); }
  .cp-input { font-size: 16px; }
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
