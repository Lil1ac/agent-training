<template>
  <router-view />
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { preloadEcharts, shouldPreloadEcharts } from '@/composables/useEchartsPreload'

onMounted(() => {
  // 只有需要 echarts 的页面才预加载，避免登录页等不需要 echarts 的页面也加载
  if (shouldPreloadEcharts()) {
    preloadEcharts()
  }
})
</script>

<style>
html, body {
  margin: 0;
  padding: 0;
  height: 100%;
}
#app {
  height: 100%;
}
</style>
