<template>
  <aside class="portal-sidebar">
    <header class="sidebar-brand"><PlatformBrand /></header>
    <nav class="nav-menu" :aria-label="space + '导航'">
      <span class="nav-section-label">{{ space }}</span>
      <slot />
    </nav>
    <footer class="sidebar-footer">
      <span class="avatar" aria-hidden="true">{{ user?.username?.slice(0, 1)?.toUpperCase() || roleLabel.slice(0, 1) }}</span>
      <div class="account"><strong :title="user?.username">{{ user?.username || roleLabel }}</strong><span v-if="user?.username">{{ roleLabel }}</span></div>
      <button type="button" class="logout-btn" title="退出登录" aria-label="退出登录" @click="logout"><el-icon><SwitchButton /></el-icon></button>
    </footer>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { SwitchButton } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import PlatformBrand from './PlatformBrand.vue'

defineProps<{ space: string }>()
const { user, logout } = useAuth()
const roleLabel = computed(() => {
  const role = user.value?.role?.toLowerCase()
  return role === 'admin' ? '管理员' : role === 'teacher' ? '教师' : '学生'
})
</script>

<style scoped>
.portal-sidebar {
  box-sizing: border-box;
  width: var(--portal-nav-width);
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--student-border);
  background: var(--student-surface);
  color: var(--student-text);
  font-family: var(--font-body);
}
.sidebar-brand {
  min-height: var(--portal-header-height);
  display: flex;
  align-items: center;
  padding-inline: 20px;
}
.nav-menu {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 4px 12px 16px;
  scrollbar-width: thin;
}
.nav-menu :deep(.nav-item) {
  box-sizing: border-box;
  display: flex;
  align-items: center;
  width: 100%;
  gap: 11px;
  min-height: 41px;
  padding: 8px 12px;
  margin-bottom: 3px;
  background: transparent;
  border: 0;
  border-radius: var(--el-border-radius-base);
  color: var(--portal-secondary);
  transition: background 140ms ease, color 140ms ease;
  font: 500 14px/1.45 var(--font-body);
  text-align: start;
  text-decoration: none;
  cursor: pointer;
}
.nav-menu :deep(.nav-item > .el-icon) { font-size: 18px; flex: none; }
@media (hover: hover) {
  .nav-menu :deep(.nav-item:hover) { color: var(--student-text); background: var(--student-hover); }
  .logout-btn:hover { background: var(--status-fail-bg); color: var(--status-fail-color); }
}
.nav-menu :deep(.nav-item.active) {
  background: var(--student-accent-soft);
  color: var(--student-accent);
  font-weight: 650;
}
.nav-menu :deep(.nav-section-label) { display: block; margin: 20px 12px 7px; font-size: 12px; font-weight: 500; color: var(--student-muted); }
.nav-menu .nav-section-label:first-child { margin-top: 12px; }
.sidebar-footer {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 16px;
  padding: 15px 4px;
  border-top: 1px solid var(--student-border);
}
.avatar {
  flex: none;
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--student-accent-soft);
  color: var(--student-accent);
  font-size: 14px;
  font-weight: 650;
}
.account { flex: 1; min-width: 0; display: grid; gap: 2px; }
.account strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.account span { color: var(--student-muted); font-size: 12px; }
.logout-btn {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--student-muted);
  font-size: 18px;
  cursor: pointer;
}
@media (max-height: 800px) and (min-width: 901px) {
  .nav-menu :deep(.nav-section-label) { margin-top: 13px; }
  .nav-menu :deep(.nav-item) { min-height: 38px; padding-block: 7px; margin-bottom: 2px; }
  .sidebar-footer { padding-block: 12px; }
}
@media (max-width: 900px) {
  .nav-menu :deep(.nav-item) { min-height: 44px; }
  .logout-btn { width: 44px; height: 44px; }
}
</style>
