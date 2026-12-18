import { onBeforeUnmount, shallowRef } from 'vue'

/** ECharts 的 Canvas 不会继承 CSS 变量，换肤时重新读取实际颜色。 */
function readPalette() {
  const styles = getComputedStyle(document.documentElement)
  const read = (key: string) => styles.getPropertyValue(key).trim()
  const text = read('--student-text')
  const muted = read('--student-muted')
  const surface = read('--student-surface')
  const grid = read('--student-border')
  return {
    text, muted, surface, grid,
    primary: read('--student-accent'),
    accent: read('--chart-secondary'),
    success: read('--status-success-color'),
    danger: read('--status-fail-color'),
    font: read('--font-body'),
    animation: !window.matchMedia('(prefers-reduced-motion: reduce)').matches,
    tooltip: { confine: true, backgroundColor: surface, borderColor: grid, textStyle: { color: text, fontSize: 13 } },
    categoryAxis: {
      axisLabel: { color: muted, hideOverlap: true },
      axisLine: { lineStyle: { color: grid } },
      axisTick: { show: false }
    },
    valueAxis: {
      axisLabel: { color: muted },
      nameTextStyle: { color: muted },
      splitLine: { lineStyle: { color: grid, type: 'dashed' } }
    }
  }
}

export function useChartPalette() {
  const palette = shallowRef(readPalette())
  const observer = new MutationObserver(() => { palette.value = readPalette() })
  observer.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-theme'] })
  onBeforeUnmount(() => observer.disconnect())
  return palette
}

type DistributionItem = { value: number; name: string; itemStyle: { color: string } }

/** 图例统一显示数值，窄图不再挤压环图两侧的引导线。 */
export function distributionOption(name: string, data: DistributionItem[], palette: ReturnType<typeof readPalette>) {
  const total = data.reduce((sum, item) => sum + item.value, 0)
  return {
    animation: palette.animation,
    tooltip: { ...palette.tooltip, trigger: 'item' },
    textStyle: { fontFamily: palette.font, color: palette.text },
    title: {
      text: total ? total.toLocaleString() : '暂无数据',
      left: 'center', top: '43%', textVerticalAlign: 'middle',
      textStyle: { color: total ? palette.text : palette.muted, fontWeight: 600, fontSize: total ? 22 : 13 },
      padding: 0
    },
    legend: {
      bottom: 0, itemWidth: 9, itemHeight: 9, icon: 'circle', itemGap: 14,
      textStyle: { color: palette.muted },
      formatter: (key: string) => key + '  ' + data.find(item => item.name === key)?.value
    },
    series: [{
      name, type: 'pie', radius: ['51%', '72%'], center: ['50%', '43%'],
      label: { show: false }, showEmptyCircle: false, padAngle: data.length > 1 ? 2 : 0,
      itemStyle: { borderRadius: 4 }, data
    }]
  }
}
