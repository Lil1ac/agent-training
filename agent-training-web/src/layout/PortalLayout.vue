<template>
  <div class="portal-layout" :class="['portal-layout--' + audience, { 'is-immersive': immersive, 'is-rail-hidden': railHidden }]">
    <div class="portal-rail">
      <!-- 移动端将同一份导航移入对话框，避免出现两组可聚焦的链接。 -->
      <Teleport :to="dialog || 'body'" :disabled="!navOpen || !dialog">
        <div :id="navId" class="portal-navigation" @click="onNavigationClick">
          <slot name="navigation" />
          <button v-if="navOpen" type="button" class="nav-close" aria-label="关闭导航" autofocus @click="closeNavigation">
            <el-icon><Close /></el-icon>
          </button>
        </div>
      </Teleport>
    </div>
    <dialog ref="dialog" class="nav-dialog" :aria-label="immersive ? '任务导航' : '工作区导航'" @close="navOpen = false" @click="onDialogClick" />
    <main class="portal-main">
      <header class="portal-header" :class="{ 'portal-header--immersive': immersive }">
        <button type="button" class="rail-toggle" :aria-expanded="!railHidden" :aria-controls="navId"
          :title="railHidden ? '展开侧栏' : '收起侧栏'" :aria-label="railHidden ? '展开侧栏' : '收起侧栏'" @click="railHidden = !railHidden">
          <el-icon><component :is="railHidden ? Expand : Fold" /></el-icon>
        </button>
        <button type="button" class="nav-trigger" :aria-label="navLabel" :aria-controls="navId" :aria-expanded="navOpen" @click="openNavigation">
          <el-icon><Fold /></el-icon><span v-if="immersive">任务导航</span>
        </button>
        <h1 v-if="!immersive" class="portal-title">{{ title }}</h1>
        <HeaderActions v-if="!immersive" :audience="audience" />
      </header>
      <div ref="content" class="portal-content" :class="{ 'edge-to-edge': edgeToEdge || immersive, 'own-padding': pageHandlesPadding }">
        <router-view />
      </div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Close, Expand, Fold } from '@element-plus/icons-vue'
import HeaderActions from '@/components/layout/HeaderActions.vue'
import { isPracticeSolve } from '@/utils/studentNavigation'

const props = defineProps<{
  audience: 'student' | 'teacher' | 'admin'
  title: string
  immersive?: boolean
  edgeToEdge?: boolean
  pageHandlesPadding?: boolean
}>()
const route = useRoute()
const dialog = ref<HTMLDialogElement>()
const content = ref<HTMLElement>()
const navOpen = ref(false)
// 桌面端的折叠设置与移动端导航对话框互不影响。
const defaultRailHidden = ref(false)
const exerciseRailHidden = ref(true)
// 进入作答画布给节点与配置留出空间；返回题库时保留原来的导航偏好。
const solving = computed(() => isPracticeSolve(route) || route.name === 'learning-problem-lab')
const railHidden = computed({
  get: () => solving.value ? exerciseRailHidden.value : defaultRailHidden.value,
  set: (hidden: boolean) => {
    if (solving.value) exerciseRailHidden.value = hidden
    else defaultRailHidden.value = hidden
  }
})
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
// 各页共用同一个滚动区。进入新页面时从标题开始，同页切换筛选条件则保留阅读位置。
watch(() => route.path, () => content.value?.scrollTo(0, 0), { flush: 'post' })
watch(() => props.title, title => { document.title = title + ' · Agent 学习平台' }, { immediate: true })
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
.portal-main { position: relative; flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; }
.portal-header {
  box-sizing: border-box;
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: var(--portal-header-height);
  padding: 8px var(--portal-gutter);
  background: var(--student-surface);
  border-bottom: 1px solid var(--student-border);
  flex: none;
}
.portal-title { flex: 1; min-width: 0; margin: 0; font-size: 18px; font-weight: 650; line-height: 1.35; }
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
.nav-trigger, .nav-dialog:not([open]) { display: none; }
.rail-toggle, .nav-trigger, .nav-close { border: 0; border-radius: 8px; background: transparent; color: var(--student-accent); cursor: pointer; }
.nav-dialog {
  position: fixed;
  inset: 0 auto 0 0;
  width: min(292px, 92vw);
  overscroll-behavior: contain;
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
  top: calc((var(--portal-header-height) - 40px) / 2);
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  font-size: 18px;
}
.rail-toggle {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  flex: none;
  margin-left: -7px;
  font-size: 20px;
  color: var(--student-muted);
}
@media (hover: hover) {
  .rail-toggle:hover, .nav-trigger:hover, .nav-close:hover { background: var(--student-accent-soft); color: var(--student-accent); }
}

@media (min-width: 901px) {
  .is-rail-hidden .portal-rail { display: none; }
  /* 沉浸工作台自带标题栏，复用它的行高，避免再占一行。 */
  .portal-header--immersive {
    position: absolute;
    z-index: 5;
    top: 0;
    left: 0;
    height: var(--portal-header-height);
    padding: 0 0 0 16px;
    background: transparent;
    border: 0;
  }
  .portal-header--immersive .rail-toggle { margin: 0; }
  .is-immersive :deep(.workbench-header-bar) { padding-left: 62px; min-height: var(--portal-header-height); box-sizing: border-box; }
}
@media (max-width: 900px) {
  .rail-toggle { display: none; }
  .portal-rail { display: none; }
  .portal-header { gap: 6px; padding: 6px 10px; }
  .portal-title { font-size: 16px; text-wrap: balance; }
  .nav-trigger { display: inline-flex; align-items: center; justify-content: center; gap: 8px; min-width: 38px; min-height: 38px; font: 600 13px var(--font-body); }
  .nav-trigger .el-icon { font-size: 20px; }
  .portal-header--immersive { display: flex; min-height: 40px; padding: 0 8px; }
  .portal-content { padding: 16px; scrollbar-gutter: auto; }
}
</style>
