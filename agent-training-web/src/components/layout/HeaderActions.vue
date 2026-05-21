<template>
  <div class="header-actions" v-if="showActions">
    <!-- Search: opens command palette -->
    <div class="search-bar" role="search" @click="commandPalette.open()">
      <el-icon><Search /></el-icon>
      <span class="search-placeholder">搜索...</span>
      <kbd class="search-kbd">Ctrl+K</kbd>
    </div>

    <!-- Notifications -->
    <el-popover
      v-model:visible="noticeOpen"
      placement="bottom-end"
      trigger="click"
      popper-class="header-action-popper"
      :width="340"
    >
      <template #reference>
        <button class="icon-action" type="button" aria-label="查看通知">
          <el-badge :value="unreadCount" :hidden="unreadCount === 0" :max="99">
            <el-icon><Bell /></el-icon>
          </el-badge>
        </button>
      </template>
      <NotificationCenter
        :audience="audience"
        @close="noticeOpen = false"
      />
    </el-popover>

    <!-- Settings -->
    <el-popover
      v-model:visible="settingsOpen"
      placement="bottom-end"
      trigger="click"
      popper-class="header-action-popper"
      :width="300"
    >
      <template #reference>
        <button class="icon-action" type="button" aria-label="打开设置">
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
      ref="commandPaletteRef"
      :audience="audience"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { Bell, Search, Setting } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/appStore'
import { useNotifications } from '@/composables/useNotifications'
import NotificationCenter from './NotificationCenter.vue'
import SettingsMenu from './SettingsMenu.vue'
import CommandPalette from './CommandPalette.vue'

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
}>()

const showActions = computed(() => props.audience === 'admin')

const appStore = useAppStore()
const { unreadCount, markAllSeen } = useNotifications()

const noticeOpen = ref(false)
const settingsOpen = ref(false)
const commandPaletteRef = ref<InstanceType<typeof CommandPalette> | null>(null)

const commandPalette = {
  open: () => commandPaletteRef.value?.open(),
  close: () => commandPaletteRef.value?.close(),
  toggle: () => commandPaletteRef.value?.toggle()
}

// Global Ctrl+K shortcut (admin only)
function onGlobalKeydown(e: KeyboardEvent) {
  if ((e.ctrlKey || e.metaKey) && e.key === 'k') {
    e.preventDefault()
    commandPalette.toggle()
  }
}

onMounted(() => {
  if (showActions.value) {
    document.addEventListener('keydown', onGlobalKeydown)
  }
})

onUnmounted(() => {
  if (showActions.value) {
    document.removeEventListener('keydown', onGlobalKeydown)
  }
})

// Mark notifications seen when bell popover closes
watch(noticeOpen, (open) => {
  if (!open) markAllSeen()
})
</script>

<style scoped>
.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* ---- search bar ---- */
.search-bar {
  display: flex;
  align-items: center;
  width: min(260px, 28vw);
  min-width: 180px;
  padding: 8px 12px;
  border: 1px solid var(--topbar-border);
  border-radius: 999px;
  background: var(--topbar-control-bg);
  color: var(--topbar-muted);
  transition: border-color 0.2s ease, background-color 0.2s ease;
  cursor: pointer;
  gap: 8px;
}

.search-bar:hover {
  border-color: var(--topbar-accent);
  background: var(--topbar-control-active-bg);
}

.search-placeholder {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: var(--placeholder-color);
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
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid transparent;
  border-radius: 999px;
  background: transparent;
  color: var(--topbar-muted);
  cursor: pointer;
  transition: color 0.2s ease, background-color 0.2s ease, border-color 0.2s ease;
}

.icon-action:hover {
  color: var(--topbar-accent);
  background: var(--topbar-control-bg);
  border-color: var(--topbar-border);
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
    gap: 6px;
  }

  .search-bar {
    width: 42vw;
    min-width: 132px;
    padding-inline: 10px;
  }

  .search-kbd {
    display: none;
  }
}
</style>

<style>
.header-action-popper {
  border-radius: 14px;
  padding: 12px 14px;
  border: 1px solid var(--panel-border) !important;
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.1), 0 2px 8px rgba(0, 0, 0, 0.06) !important;
}
</style>
