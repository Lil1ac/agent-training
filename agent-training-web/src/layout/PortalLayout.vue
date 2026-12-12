<template>
  <div class="portal-layout" :class="['portal-layout--' + audience, { 'is-immersive': immersive }]">
    <div class="portal-rail">
      <!-- 移动端复用同一份侧栏实例，切换窗口宽度不会重复加载任务树。 -->
      <Teleport :to="dialog || 'body'" :disabled="!navOpen || !dialog">
        <div :id="navId" class="portal-navigation" @click="onNavigationClick">
          <slot name="navigation" />
          <button v-if="navOpen" type="button" class="nav-close" aria-label="关闭导航" @click="closeNavigation">
            <el-icon><Close /></el-icon>
          </button>
        </div>
      </Teleport>
    </div>
    <dialog ref="dialog" class="nav-dialog" :aria-label="immersive ? '任务导航' : '工作区导航'" @close="navOpen = false" @click="onDialogClick" />
    <main class="portal-main">
      <header class="portal-header" :class="{ 'portal-header--immersive': immersive }">
        <button type="button" class="nav-trigger" :aria-label="navLabel" :aria-controls="navId" :aria-expanded="navOpen" @click="openNavigation">
          <el-icon><Fold /></el-icon><span v-if="immersive">任务导航</span>
        </button>
        <h1 v-if="!immersive" class="portal-title">{{ title }}</h1>
        <HeaderActions v-if="!immersive" :audience="audience" />
      </header>
      <div class="portal-content" :class="{ 'edge-to-edge': edgeToEdge || immersive, 'own-padding': pageHandlesPadding }">
        <router-view />
      </div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Close, Fold } from '@element-plus/icons-vue'
import HeaderActions from '@/components/layout/HeaderActions.vue'

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
  title: string
  immersive?: boolean
  edgeToEdge?: boolean
  pageHandlesPadding?: boolean
}>()
const route = useRoute()
const dialog = ref<HTMLDialogElement>()
const navOpen = ref(false)
const navId = computed(() => props.audience + '-navigation')
const navLabel = computed(() => props.immersive ? '任务导航' : '打开导航')
let narrowScreen: MediaQueryList | undefined

async function openNavigation() {
  navOpen.value = true
  await nextTick()
  dialog.value?.showModal()
}
function closeNavigation() { dialog.value?.close() }
function onNavigationClick(event: MouseEvent) {
  if (navOpen.value && (event.target as Element).closest('a[href]')) closeNavigation()
}
function onDialogClick(event: MouseEvent) {
  if (event.target === dialog.value) closeNavigation()
}
function syncScreen() {
  if (!narrowScreen?.matches && navOpen.value) closeNavigation()
}
watch(() => route.fullPath, closeNavigation)
onMounted(() => {
  narrowScreen = window.matchMedia('(max-width: 900px)')
  narrowScreen.addEventListener('change', syncScreen)
})
onUnmounted(() => narrowScreen?.removeEventListener('change', syncScreen))
</script>

<style scoped>
.portal-layout {
  height: 100vh;
  height: 100dvh;
  display: flex;
  min-width: 0;
  background: var(--student-shell-bg);
  color: var(--student-text);
  font-family: var(--font-body);
}
.portal-rail { width: var(--portal-nav-width); flex: none; }
.portal-navigation { position: relative; height: 100%; }
.portal-main { flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; }
.portal-header {
  box-sizing: border-box;
  display: flex;
  align-items: center;
  gap: 14px;
  min-height: var(--portal-header-height);
  padding: 8px var(--portal-gutter);
  background: var(--student-surface);
  border-bottom: 1px solid var(--student-border);
  flex: none;
}
.portal-title { flex: 1; min-width: 0; margin: 0; font-size: clamp(17px, 1.5vw, 22px); font-weight: 650; line-height: 1.35; }
.portal-content {
  flex: 1;
  min-height: 0;
  min-width: 0;
  overflow: auto;
  padding: var(--portal-gutter);
  scrollbar-gutter: stable;
}
.portal-content.own-padding { padding: 0; }
.portal-content.edge-to-edge { padding: 0; overflow: hidden; scrollbar-gutter: auto; }
.portal-header--immersive, .nav-trigger, .nav-dialog:not([open]) { display: none; }
.nav-trigger, .nav-close { border: 0; border-radius: 8px; background: transparent; color: var(--student-accent); cursor: pointer; }
.nav-dialog {
  position: fixed;
  inset: 0 auto 0 0;
  width: min(280px, 85vw);
  height: 100dvh;
  max-height: none;
  max-width: none;
  padding: 0;
  margin: 0;
  border: 0;
  background: var(--student-surface);
  color: var(--student-text);
}
.nav-dialog::backdrop { background: var(--portal-scrim); }
.nav-dialog :deep(.portal-sidebar) { width: 100%; }
.nav-close {
  position: absolute;
  right: 8px;
  top: 23px;
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  font-size: 18px;
}
@media (max-width: 900px) {
  .portal-rail { display: none; }
  .portal-header { gap: 9px; padding: 6px 12px; }
  .nav-trigger { display: inline-flex; align-items: center; justify-content: center; gap: 8px; min-width: 38px; min-height: 38px; font: 600 13px var(--font-body); }
  .nav-trigger .el-icon { font-size: 20px; }
  .nav-trigger:hover, .nav-close:hover { background: var(--student-accent-soft); }
  .portal-header--immersive { display: flex; min-height: 40px; padding: 0 8px; }
  .portal-content { padding: 16px; scrollbar-gutter: auto; }
}
</style>
