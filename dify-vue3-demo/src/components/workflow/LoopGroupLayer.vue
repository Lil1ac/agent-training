<template>
  <div class="loop-group-layer" :style="layerStyle">
    <div
      v-for="box in loopBoxes"
      :key="box.loopId"
      class="loop-group-box"
      :style="{
        left: (box.x - layerOrigin.x) + 'px',
        top: (box.y - layerOrigin.y) + 'px',
        width: box.width + 'px',
        height: box.height + 'px'
      }"
    >
      <div class="loop-group-box__header">
        <span class="loop-group-box__icon" aria-hidden="true">↻</span>
        <span class="loop-group-box__title">循环</span>
        <span class="loop-group-box__tag">LOOP</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useVueFlow } from '@vue-flow/core'

const PADDING = 24
const HEADER_HEIGHT = 36
const DEFAULT_NODE_WIDTH = 244
const DEFAULT_NODE_HEIGHT = 97
const LOOP_NODE_MIN_WIDTH = 220
const LAYER_PADDING = 400

const { getNodes } = useVueFlow()

const nodeRect = (n: any) => {
  const w = n.measured?.width ?? n.width ?? (n.data?.type === 'loop' || n.data?.originalType === 'loop' ? LOOP_NODE_MIN_WIDTH : DEFAULT_NODE_WIDTH)
  const h = n.measured?.height ?? n.height ?? (n.data?.type === 'loop' || n.data?.originalType === 'loop' ? 120 : DEFAULT_NODE_HEIGHT)
  const x = n.position?.x ?? 0
  const y = n.position?.y ?? 0
  return { x, y, w, h, maxX: x + w, maxY: y + h }
}

const loopBoxes = computed(() => {
  const list = getNodes.value || []
  const loopNodes = list.filter((n: any) => (n.data?.type || n.data?.originalType) === 'loop')
  if (loopNodes.length === 0) return []

  return loopNodes.map((loopNode: any) => {
    const loopId = loopNode.id
    const members = list.filter(
      (n: any) => n.id === loopId || n.data?.loop_id === loopId
    )
    if (members.length === 0) {
      const r = nodeRect(loopNode)
      return {
        loopId,
        x: r.x - PADDING,
        y: r.y - PADDING - HEADER_HEIGHT,
        width: r.w + PADDING * 2,
        height: r.h + PADDING * 2 + HEADER_HEIGHT
      }
    }
    let minX = Infinity
    let minY = Infinity
    let maxX = -Infinity
    let maxY = -Infinity
    members.forEach((n: any) => {
      const r = nodeRect(n)
      minX = Math.min(minX, r.x)
      minY = Math.min(minY, r.y)
      maxX = Math.max(maxX, r.maxX)
      maxY = Math.max(maxY, r.maxY)
    })
    return {
      loopId,
      x: minX - PADDING,
      y: minY - PADDING - HEADER_HEIGHT,
      width: maxX - minX + PADDING * 2,
      height: maxY - minY + PADDING * 2 + HEADER_HEIGHT
    }
  })
})

const layerOrigin = computed(() => {
  if (loopBoxes.value.length === 0) return { x: 0, y: 0 }
  let minX = Infinity
  let minY = Infinity
  loopBoxes.value.forEach((b) => {
    minX = Math.min(minX, b.x)
    minY = Math.min(minY, b.y)
  })
  return { x: minX - LAYER_PADDING, y: minY - LAYER_PADDING }
})

const layerStyle = computed(() => {
  if (loopBoxes.value.length === 0) {
    return { position: 'absolute' as const, left: 0, top: 0, width: 0, height: 0, pointerEvents: 'none' as const }
  }
  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity
  loopBoxes.value.forEach((b) => {
    minX = Math.min(minX, b.x)
    minY = Math.min(minY, b.y)
    maxX = Math.max(maxX, b.x + b.width)
    maxY = Math.max(maxY, b.y + b.height)
  })
  const w = Math.max(maxX - minX + LAYER_PADDING * 2, 100)
  const h = Math.max(maxY - minY + LAYER_PADDING * 2, 100)
  const origin = layerOrigin.value
  return {
    position: 'absolute' as const,
    left: origin.x + 'px',
    top: origin.y + 'px',
    width: w + 'px',
    height: h + 'px',
    pointerEvents: 'none' as const
  }
})
</script>

<style scoped>
.loop-group-layer {
  z-index: 0;
}

.loop-group-box {
  position: absolute;
  border: 1.5px solid #22c55e;
  border-radius: 12px;
  background: rgba(240, 253, 244, 0.85);
  box-sizing: border-box;
  box-shadow: 0 1px 3px rgba(34, 197, 94, 0.08);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.loop-group-box__header {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  min-height: 36px;
  padding: 0 12px;
  background: rgba(34, 197, 94, 0.06);
  border-bottom: 1px solid rgba(34, 197, 94, 0.2);
  flex-shrink: 0;
}

.loop-group-box__icon {
  font-size: 14px;
  color: #16a34a;
  line-height: 1;
}

.loop-group-box__title {
  font-size: 13px;
  font-weight: 600;
  color: #15803d;
}

.loop-group-box__tag {
  font-size: 10px;
  color: #22c55e;
  opacity: 0.9;
  margin-left: 4px;
  text-transform: uppercase;
  letter-spacing: 0.02em;
}
</style>
