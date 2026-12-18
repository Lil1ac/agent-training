<template>
  <el-dropdown trigger="click" placement="bottom-end" @command="setTheme">
    <button type="button" class="theme-trigger" :aria-label="'外观设置，当前' + selected.label" title="外观设置">
      <el-icon><component :is="selected.icon" /></el-icon>
    </button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="item in options" :key="item.value" :command="item.value" :icon="item.icon">
          <span class="theme-label">{{ item.label }}</span>
          <el-icon v-if="item.value === app.theme" class="theme-check" aria-label="已选中"><Check /></el-icon>
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Check, Monitor, Moon, Sunny } from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/appStore'

// 非管理员只需本地外观偏好，不能为切换主题挂载管理端的服务检测。
const app = useAppStore()
const options = [
  { value: 'system', label: '跟随系统', icon: Monitor },
  { value: 'light', label: '浅色', icon: Sunny },
  { value: 'dark', label: '深色', icon: Moon }
] as const
const selected = computed(() => options.find(item => item.value === app.theme) ?? options[0])
function setTheme(value: typeof app.theme) { app.theme = value }
</script>

<style scoped>
.theme-trigger {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border: 1px solid transparent;
  border-radius: var(--el-border-radius-base);
  background: transparent;
  color: var(--portal-secondary);
  font-size: 18px;
  cursor: pointer;
}
.theme-label { min-width: 74px; }
.theme-check { color: var(--student-accent); }
.theme-trigger[aria-expanded="true"] { background: var(--student-accent-soft); color: var(--student-accent); }
@media (hover: hover) {
  .theme-trigger:hover { background: var(--student-accent-soft); color: var(--student-accent); }
}
</style>
