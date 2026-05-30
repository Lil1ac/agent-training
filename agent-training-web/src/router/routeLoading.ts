import { ref } from 'vue'
import NProgress from 'nprogress'
import 'nprogress/nprogress.css'

// 配置进度条颜色匹配项目主题绿
NProgress.configure({
  showSpinner: false,
  speed: 200,
  trickleSpeed: 80,
})

export const isRouteLoading = ref(false)

/**
 * 路由切换开始 → 启动进度条
 * 路由切换结束 → 完成进度条
 * 路由切换失败 → 终止进度条
 */
export function startRouteLoading() {
  isRouteLoading.value = true
  NProgress.start()
}

export function doneRouteLoading() {
  isRouteLoading.value = false
  NProgress.done()
}

export function abortRouteLoading() {
  isRouteLoading.value = false
  NProgress.done()
}
