<template>
  <PortalSidebarFrame space="学员空间">
    <PortalNavLink name="learning-dashboard" label="Agent 题库" :icon="Reading" :active="isPractice" />
    <PortalNavLink name="learning-overview" label="实训工作台" :icon="Monitor" :active="isTraining" />
    <PortalNavLink name="learning-exams" label="公开测试" :icon="Tickets" :active="String(route.name).includes('exam')" />
    <PortalNavLink name="learning-knowledge" label="我的知识库" :icon="Collection" />
    <span class="nav-section-label">学习分析</span>
    <PortalNavLink name="learning-execution-trace" label="我的执行记录" :icon="Clock" />
    <PortalNavLink name="learning-my-statistics" label="我的统计" :icon="DataAnalysis" />
    <template v-if="isTeacher">
      <span class="nav-section-label">切换工作区</span>
      <PortalNavLink v-if="isAdmin" name="admin-overview" label="管理端" :icon="Setting" />
      <PortalNavLink name="workspace-dashboard" label="教师工作台" :icon="OfficeBuilding" />
    </template>
  </PortalSidebarFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Reading, Monitor, Tickets, Collection, Clock, DataAnalysis, OfficeBuilding, Setting } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import { isPracticeSolve } from '@/utils/studentNavigation'
import PortalSidebarFrame from './PortalSidebarFrame.vue'
import PortalNavLink from './PortalNavLink.vue'

const route = useRoute()
const { user } = useAuth()
const isAdmin = computed(() => user.value?.role?.toLowerCase() === 'admin')
const isTeacher = computed(() => isAdmin.value || user.value?.role?.toLowerCase() === 'teacher')

// 任务目录由工作台加载，侧栏只根据当前路由标记所属入口。
const isPractice = computed(() => isPracticeSolve(route) ||
  ['learning-problem', 'learning-problem-lab', 'learning-submission'].includes(String(route.name)))
const isTraining = computed(() => !isPractice.value &&
  ['learning-training-mode', 'learning-training-standard', 'learning-training-experiment'].includes(String(route.name)))
</script>
