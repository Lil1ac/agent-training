<template>
  <PortalLayout audience="student" :title="title" :immersive="immersive">
    <template #navigation><StudentSidebar /></template>
  </PortalLayout>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import StudentSidebar from '@/components/layout/StudentSidebar.vue'
import PortalLayout from './PortalLayout.vue'

const route = useRoute()
const titles: Record<string, string> = {
  'learning-exams': '公开测试',
  'learning-exam': '测试详情',
  'learning-dashboard': '实训首页',
  'learning-student-workflow': '实训工作台',
  'learning-training-mode': '选择演练模式',
  'learning-training-standard': '标准演练工作台',
  'learning-training-experiment': '自由实验工作台',
  'learning-knowledge': '我的知识库',
  'learning-execution-trace': '我的执行记录',
  'learning-my-statistics': '我的统计',
  'learning-training-exam': '测试工作台',
}
const title = computed(() => titles[String(route.name)] || 'Agent 学习平台')
const immersive = computed(() => {
  const name = String(route.name)
  return name === 'learning-student-workflow' || (name.startsWith('learning-training-') && name !== 'learning-training-mode')
})
</script>
