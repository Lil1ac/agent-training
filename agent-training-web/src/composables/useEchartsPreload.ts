/**
 * 空闲时预加载 echarts chunk
 * 用户在首页阅读时，echarts 在后台静默下载完成
 */

let preloaded = false

export function preloadEcharts() {
  if (preloaded) return
  preloaded = true

  // requestIdleCallback：浏览器空闲时下载，不阻塞首屏渲染
  const doPreload = () => {
    // 动态 import 触发 echarts chunk 预加载（后台下载，不阻塞渲染）
    import('echarts/core')
  }

  if ('requestIdleCallback' in window) {
    requestIdleCallback(doPreload, { timeout: 4000 })
  } else {
    setTimeout(doPreload, 2000)
  }
}
