<template>
  <router-view />
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { preloadEcharts } from '@/composables/useEchartsPreload'

onMounted(() => {
  // 首屏渲染完成后，静默预加载 echarts chunk
  preloadEcharts()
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
