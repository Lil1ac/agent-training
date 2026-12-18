<template>
  <section class="teaching-tools">
    <div class="shelf-title">
      <b>工具箱</b>
      <button type="button" @click="expanded = !expanded">{{ expanded ? '收起' : '全部工具' }}</button>
    </div>
    <small>拖到智能体上按需调用，放到空白处固定执行。选中智能体后也可点击添加。</small>
    <span v-if="error" class="tool-error">
      工具目录加载失败
      <button type="button" @click="load">重试</button>
    </span>
    <div class="tool-list">
      <button
        v-for="tool in shown"
        :key="tool.name"
        type="button"
        draggable="true"
        :disabled="readonly"
        @dragstart="start($event, tool.name)"
        @click="add(tool.name)"
        :title="tool.description"
      >
        <el-icon><SetUp /></el-icon>
        {{ toolLabel(tool.name) }}
        <el-icon><Plus /></el-icon>
      </button>
    </div>
  </section>
</template>
<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, SetUp } from '@element-plus/icons-vue'
import labApi from '@/api/labApi'
import type { WorkflowCapabilities } from '@/utils/workflowGraphSpec'
import { toolNames, toolLabel, toolMime } from './nodeGuide'
const props = defineProps<{
  selected?: { id: string; data?: { type?: string } }
  preferred?: string[]
  readonly?: boolean
}>()
const emit = defineEmits<{ attach: [id: string, tool: string] }>()
const tools = ref<WorkflowCapabilities['tools']>([]),
  expanded = ref(false),
  error = ref(false)
const shown = computed(() => {
  const priority = props.preferred || []
  const visible = tools.value.filter((t) => Object.prototype.hasOwnProperty.call(toolNames, t.name))
  const first = visible.filter((t) => priority.includes(t.name))
  return expanded.value ? visible : first.length ? first : visible.slice(0, 3)
})
function add(name: string) {
  if (props.selected?.data?.type !== 'agent')
    return ElMessage.info('先选中一个智能体，再点工具名称授权。也可以拖拽到画布。')
  emit('attach', props.selected.id, name)
}
function start(event: DragEvent, name: string) {
  if (!event.dataTransfer) return
  event.dataTransfer.setData(toolMime, name)
  event.dataTransfer.effectAllowed = 'move'
}
async function load() {
  error.value = false
  try {
    tools.value = (await labApi.getWorkflowCapabilities()).tools
  } catch {
    error.value = true
  }
}
onMounted(load)
</script>
<style scoped>
.teaching-tools {
  background: var(--student-surface);
  display: flex;
  flex-direction: column;
  padding: 12px;
  border-top: 1px solid var(--student-border);
  max-height: 42%;
  min-height: 120px;
  gap: 6px;
}
.teaching-tools small,
.tool-error {
  font-size: 11px;
  line-height: 1.6;
  color: var(--student-muted);
}
.shelf-title {
  display: flex;
  justify-content: space-between;
  font-size: 14px;
}
.teaching-tools button {
  font-family: inherit;
  color: var(--practice-accent);
  border: 0;
  background: transparent;
  font-size: 12px;
  cursor: pointer;
}
.tool-list {
  overflow-y: auto;
  min-height: 0;
}
.tool-list button {
  color: var(--student-text);
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 7px 5px;
  border-radius: 6px;
  cursor: grab;
}
.tool-list button:hover {
  background: var(--practice-soft);
}
.tool-list button i {
  color: var(--practice-accent);
  font-size: 15px;
}
.tool-list button i:last-child {
  margin-left: auto;
}
</style>
