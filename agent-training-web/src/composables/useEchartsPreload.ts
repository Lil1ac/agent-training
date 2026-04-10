/**
 * 预加载 echarts chunk
 * 只有在需要 echarts 的页面才触发预加载，避免登录页等不需要 echarts 的页面也加载
 */

// 记录是否已预加载
let preloaded = false

export function preloadEcharts() {
  if (preloaded) return
  preloaded = true

  // 立即开始预加载（不等待 idle），首屏渲染完成后尽早触发下载
  const doPreload = () => {
    // 动态 import 触发完整 echarts chunk 预加载
    // 使用 Promise.all 并行加载多个 echarts 子模块，尽早完成预加载
    Promise.all([
      import('echarts/core'),
      import('echarts/charts'),
      import('echarts/components'),
      import('echarts/renderers'),
    ])
  }

  // 不再等待 idle，首屏渲染完成后立即触发
  // requestIdleCallback 的 timeout 太长（4s），导致预加载延迟
  if ('requestIdleCallback' in window) {
    requestIdleCallback(doPreload, { timeout: 1000 })
  } else {
    setTimeout(doPreload, 500)
  }
}

// 判断当前路径是否可能需要 echarts
export function shouldPreloadEcharts(): boolean {
  const path = window.location.pathname
  // 登录页（/login）和首页（/）不需要 echarts
  if (path === '/login' || path === '/' || path === '/agent/login' || path === '/agent/' || path === '/agent') {
    return false
  }
  return true
}
