<template>
  <BaseEdge :id="id" :path="line[0]" :marker-end="markerEnd" :style="style" />
  <EdgeLabelRenderer v-if="editable">
    <button
      type="button"
      class="insert-edge nodrag nopan"
      :data-insert-edge="id"
      :style="position"
      @click.stop="$emit('choose', id)"
      @dragover.prevent
      @pointerdown.stop
      title="点击添加节点，或将节点拖到这里"
      aria-label="在连线上插入节点"
    >
      <el-icon><Plus /></el-icon>
    </button>
  </EdgeLabelRenderer>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { BaseEdge, EdgeLabelRenderer, getSmoothStepPath, type EdgeProps } from '@vue-flow/core'
import { Plus } from '@element-plus/icons-vue'
defineOptions({ inheritAttrs: false })
// Vue Flow 在测量节点后才确定端点。逐个声明坐标，使缩放、移动和字段展开后连线跟随端口。
const props = defineProps<
  Pick<
    EdgeProps,
    | 'id'
    | 'sourceX'
    | 'sourceY'
    | 'targetX'
    | 'targetY'
    | 'sourcePosition'
    | 'targetPosition'
    | 'markerEnd'
    | 'style'
  > & { editable: boolean }
>()
defineEmits<{ choose: [id: string] }>()
const line = computed(() => getSmoothStepPath(props))
const position = computed(() => ({
  transform: 'translate(-50%,-50%) translate(' + line.value[1] + 'px,' + line.value[2] + 'px)'
}))
</script>
<style scoped>
.insert-edge {
  position: absolute;
  pointer-events: all;
  cursor: pointer;
  background: var(--student-surface);
  color: var(--practice-accent);
  border: 1px solid var(--practice-rule);
  width: 24px;
  height: 24px;
  border-radius: 50%;
  padding: 0;
  display: grid;
  place-items: center;
  font-size: 15px;
  box-shadow: var(--portal-shadow);
}
.insert-edge:hover,
.insert-edge:focus-visible {
  border-color: var(--practice-accent);
  background: var(--practice-soft);
}
</style>
