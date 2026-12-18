<template>
  <el-config-provider :locale="zhCn">
    <router-view />
  </el-config-provider>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { useAppStore } from '@/stores/appStore'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { preloadEcharts, shouldPreloadEcharts } from '@/utils/echartsPreload'

// 登录与回调页没有工作区组件，也要读取同一份主题和密度偏好。
useAppStore()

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
