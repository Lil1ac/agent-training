<template>
  <div
    class="custom-node"
    :class="{
      'is-selected': selected,
      'is-locked': isLocked,
      'has-execution': !!data.executionStep,
      'execution-running': isExecutionRunning,
      'execution-success': isExecutionSuccess,
      'execution-failed': isExecutionFailed,
      'has-multi-handles': showMultiSourceHandles
    }"
    :style="{ '--node-ink': getNodeColor(normalizedType), '--branch-height': (72 + sourceHandles.length * 24) + 'px' }"
    @mouseleave="onMouseLeave"
  >
    <Handle v-if="normalizedType !== 'start'" id="target" type="target" :position="Position.Left" class="custom-target-handle"
      :title="readOnly ? undefined : '输入端口 · 将上游连线拖到这里'" />
    <div class="node-header">
      <el-icon class="node-icon"><component :is="getIcon(normalizedType)" /></el-icon>
      <div class="node-heading">
        <span class="node-title" :title="data.label">{{ data.label || nodeTypeLabel }}</span>
        <span v-if="data.label && data.label !== nodeTypeLabel" class="node-type">{{ nodeTypeLabel }}</span>
      </div>
      <span v-if="isBreakpoint" class="node-breakpoint-dot" title="断点" />
      <el-icon v-if="isLocked" class="lock-icon"><Lock /></el-icon>
      
      <!-- 操作菜单：如果有可用操作则始终渲染 -->
      <div v-if="hasActions" class="node-actions">
         <button type="button" class="more-btn nodrag" aria-label="节点操作" :aria-expanded="showMenu" @click.stop="toggleMenu"><el-icon><MoreFilled /></el-icon></button>
         
         <!-- 下拉菜单 -->
         <div v-if="showMenu" class="action-menu" @click.stop>
            <button v-if="canDelete" type="button" class="menu-item delete nodrag" @click="onDelete">
               <el-icon><Delete /></el-icon>
               <span>删除</span>
            </button>
         </div>
      </div>
    </div>
    
    <div class="node-body">
      <!-- LLM：模型徽章 -->
      <div v-if="normalizedType === 'llm' && llmModelLabel" class="node-model-badge">
        <el-icon class="node-model-badge-icon"><ChatDotRound /></el-icon>
        <span>{{ llmModelLabel }}</span>
      </div>
      <!-- 模板/Prompt 节点：一行预览（点击节点打开配置） -->
      <div v-else-if="normalizedType === 'template-transform' && promptPreviewText" class="node-prompt-preview" :title="props.readOnly ? '点击查看节点配置' : '点击节点编辑'">
        <el-icon class="node-prompt-preview-icon"><Document /></el-icon>
        <span>{{ promptPreviewText }}</span>
      </div>
      <!-- 让每条判断与实际出口同高。执行状态留在最后一条判断下方。 -->
      <div v-else-if="normalizedType === 'if-else'" class="branch-rules">
        <div
          v-for="(handle, index) in sourceHandles"
          :key="handle.id"
          class="branch-rule"
          :style="{ top: branchPortTop(index) }"
          :title="handle.label + ' · ' + nodeCardSummaryLines[index]"
        >{{ nodeCardSummaryLines[index] }}</div>
      </div>
      <!-- 各节点类型画布 card 摘要：仅展示第一行，多行时完整内容放 hover Popover（LLM/template 已用徽章/预览） -->
      <template v-else-if="nodeCardSummaryLines.length && normalizedType !== 'llm' && normalizedType !== 'template-transform'">
        <div class="node-desc node-card-summary">
          <div class="branch-line" :title="nodeCardSummaryLines[0]">{{ nodeCardSummaryLines[0] }}</div>
          <div v-if="normalizedType === 'agent' && nodeCardSummaryLines.length > 1" class="branch-line agent-tools"
              :title="nodeCardSummaryLines[1]">{{ nodeCardSummaryLines[1] }}</div>
            <el-popover v-else-if="nodeCardSummaryLines.length > 1" placement="top" :width="260" trigger="hover" popper-class="node-summary-detail-popover">
            <template #reference>
              <span class="summary-detail-trigger" title="查看详情">…</span>
            </template>
            <div v-for="(line, i) in nodeCardSummaryLines" :key="i" class="branch-line">{{ line }}</div>
          </el-popover>
        </div>
      </template>
      <div v-else-if="data.desc" class="node-desc">{{ data.desc }}</div>
      <template v-if="data.executionStep">
        <el-popover
          placement="top"
          :width="320"
          trigger="hover"
          popper-class="custom-node-exec-popover"
        >
          <template #reference>
            <div class="node-exec-tag" :class="execTagClass">
              <span v-if="isExecutionRunning" class="exec-tag-spinner" />
              <template v-else>
                <el-icon v-if="isExecutionFailed" class="exec-tag-icon exec-tag-icon--fail"><CircleClose /></el-icon>
                <el-icon v-else-if="isExecutionSuccess" class="exec-tag-icon exec-tag-icon--ok"><CircleCheck /></el-icon>
              </template>
              <span class="exec-tag-text">{{ execTagLabel }}</span>
            </div>
          </template>
          <div class="node-run-popover-content">
            <div class="popover-line" v-if="executionPopoverTitle">{{ executionPopoverTitle }}</div>
            <div class="popover-block" v-if="executionPopoverDetail">{{ executionPopoverDetail }}</div>
            <div class="popover-meta" v-if="executionPopoverMeta">{{ executionPopoverMeta }}</div>
          </div>
        </el-popover>
      </template>
    </div>

    <div v-if="fields.length" class="output-fields nodrag nopan nowheel" @click.stop>
      <span v-for="field in fields" :key="field.value" draggable="true"
        :title="field.label + ' · ' + field.type + '，可拖到右侧高亮参数'"
        @dragstart="drag.start($event,id,field)" @dragend="drag.end">{{ field.label }}</span>
    </div>
    <!-- 多出口（if-else / question-classifier）：handle 直接带 top 内联样式 -->
    <template v-if="showMultiSourceHandles">
      <!-- 标签层：纯展示，不影响 handle 布局 -->
      <div class="if-else-handle-labels" aria-hidden="true">
        <div
          v-for="(h, idx) in sourceHandles"
          :key="`lbl-${h.id}`"
          class="if-else-handle-label"
          :style="{ top: branchPortTop(idx) }"
        >{{ h.label }}</div>
      </div>
      <!-- handle 层：top 直接写在 Handle 上，位置由 Vue Flow 保持 -->
      <Handle
        v-for="(h, idx) in sourceHandles"
        :key="`hdl-${h.id}`"
        :id="h.id"
        type="source"
        :position="Position.Right"
        class="custom-source-handle if-else-handle"
        :title="readOnly ? undefined : h.label + ' 出口 · 拖到下一节点左侧的输入端口'"
        :style="{ top: branchPortTop(idx) }"
      />
    </template>
    <Handle
      v-else-if="!['end', 'answer', 'loop-end'].includes(normalizedType)"
      id="source"
      type="source"
      :position="Position.Right"
      class="custom-source-handle"
      :title="readOnly ? undefined : '输出端口 · 拖到下一节点左侧的输入端口'"
    >
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { Lock, MoreFilled, Plus, Delete, CircleCheck, CircleClose, ChatDotRound, Document } from '@element-plus/icons-vue'
import { nodeLabel } from '@/utils/workflowGraphSpec'
import { useVariableDrag } from './composables/useVariableDrag'
import { getCanvasSummary, getNodeColor, getIcon, getNodeTypeLabel, getSourceHandles } from './nodes'
import { ElMessage } from 'element-plus'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { useTaskStore } from '@/stores/taskStore'
import { formatDurationSeconds, traceStatusLabel } from '@/utils/executionTraceFormat'

const props = withDefaults(
  defineProps<{
    id: string
    data: any
    selected: boolean
    readOnly?: boolean
    stepPolicy?: any
    breakpointNodeIds?: string[]
  }>(),
  { breakpointNodeIds: () => [] }
)

const drag = useVariableDrag()
const fields = computed(() => drag.scope?.enabled.value
  ? drag.scope.fields.value.find(g => g.id === props.id)?.options ?? [] : [])
const showMenu = ref(false)
const { removeNodes } = useVueFlow()
const { canDeleteNode } = useWorkflowPermission()
const taskStore = useTaskStore()

const isProtectedNode = computed(() => {
  const type = props.data?.originalType || props.data?.type
  return type === 'start' || type === 'end'
})

const isBreakpoint = computed(() => (props.breakpointNodeIds || []).includes(props.id))

const isLocked = computed(() => {
  if (taskStore.stepPolicy && taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(props.id)) return true
  const policy = props.stepPolicy
  if (policy?.allowEditNodeIds?.length && !policy.allowEditNodeIds.includes(props.id)) return true
  return taskStore.graphConfig?.nodes?.[props.id]?.lockPosition === true
})

const canDelete = computed(() => {
  if (props.readOnly) return false
  const type = props.data?.originalType || props.data?.type
  return canDeleteNode(props.id, { stepPolicy: props.stepPolicy, nodeType: type })
})

const hasActions = computed(() => {
  // 检查是否有可用操作。当前只有“删除”是一个操作。
  // 如果稍后添加“复制”或其他操作，将它们包含在这里。
  return canDelete.value
})

const onDelete = () => {
  if (!canDelete.value) {
    if (props.stepPolicy && isProtectedNode.value) {
      ElMessage.warning('模板节点不允许删除')
    } else {
      ElMessage.warning('当前节点不允许删除')
    }
    showMenu.value = false
    return
  }
  removeNodes([props.id])
  showMenu.value = false
}

const toggleMenu = () => {
  showMenu.value = !showMenu.value
}
// 点击外部关闭菜单逻辑通常需要全局监听，这里简单处理：鼠标离开节点时关闭菜单
const onMouseLeave = () => {
  showMenu.value = false
}

const normalizedType = computed(() => {
  const t = (props.data?.originalType || 'default').toLowerCase()
  return t.replace(/_/g, '-')
})

/** 标签和连接点共享行坐标，确保分支较多时仍能逐项对齐 */
function branchPortTop(index: number): string {
  // 条件摘要的首行给标题分隔线留白，分类节点沿用原来的端口位置。
  const first = normalizedType.value === 'if-else' ? 76 : 68
  return `${first + index * 24}px`
}

/** 多分支节点出口：if-else 为 IF/ELIF/ELSE，question-classifier 为每个分类一个出口（id=class.id） */
const sourceHandles = computed(() => {
  return getSourceHandles(normalizedType.value, props.data || {}, { nodeId: props.id })
})

/** 是否展示多出口（if-else 至少 2 个，question-classifier 至少 1 个分类） */
const showMultiSourceHandles = computed(() => {
  return sourceHandles.value.length > 0
})

const nodeTypeLabel = computed(() => nodeLabel(normalizedType.value,
  (getNodeTypeLabel(normalizedType.value) || props.data?.originalType) ?? ''))

/** LLM 节点：模型名（用于徽章展示），支持 data.model 为字符串或对象 { name } */
const llmModelLabel = computed(() => {
  if (normalizedType.value !== 'llm') return ''
  const m = props.data?.model
  return (typeof m === 'string' ? m : m?.name) || '未选模型'
})

/** 模板/Prompt 类节点：前 20 字预览（用于微缩展示） */
const promptPreviewText = computed(() => {
  return nodeCardSummaryLines.value[0] || ''
})

/** 各节点类型画布 card 摘要（返回一行或多行，无摘要时为空数组） */
const nodeCardSummaryLines = computed((): string[] => {
  return getCanvasSummary(normalizedType.value, props.data || {}, { nodeId: props.id })
})



const step = computed(() => props.data?.executionStep)

const isExecutionRunning = computed(() => step.value?.event === 'node_started')
const isExecutionSuccess = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED'
})
const isExecutionFailed = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'FAILED' || s === 'ERROR'
})

const execTagClass = computed(() => {
  if (isExecutionRunning.value) return 'exec-tag--running'
  if (isExecutionFailed.value) return 'exec-tag--fail'
  return isExecutionSuccess.value ? 'exec-tag--ok' : 'exec-tag--neutral'
})

const execTagLabel = computed(() => {
  if (isExecutionRunning.value) return '处理中...'
  if (isExecutionFailed.value) return '失败'
  if (!isExecutionSuccess.value) return traceStatusLabel(step.value?.status || 'UNKNOWN')
  const type = (step.value?.node_type || props.data?.originalType || '').toLowerCase()
  if (type === 'start') return '已输入'
  if (type === 'end') return '已完成'
  const elapsed = step.value?.elapsed_time
  if (elapsed != null) return formatDurationSeconds(Number(elapsed))
  return '完成'
})

// Popover 稍详：标题行
const executionPopoverTitle = computed(() => {
  const step = props.data?.executionStep
  if (!step) return ''
  const type = (step.node_type || props.data?.originalType || '').toLowerCase()
  if (type.includes('knowledge') || type.includes('retrieval')) {
    const inp = step.inputs as Record<string, unknown> | undefined
    const q = (inp?.query ?? inp?.query_text ?? inp?.input) as string | undefined
    return typeof q === 'string' ? `检索: ${q}` : ''
  }
  if (type.includes('llm') || type.includes('agent')) return 'LLM 本次运行'
  if (type === 'start') return '开始节点'
  if (type === 'end') return '结束节点'
  return '本次运行'
})

// Popover 稍详：内容块（多行摘要）
const executionPopoverDetail = computed(() => {
  const step = props.data?.executionStep
  if (!step) return ''
  const type = (step.node_type || props.data?.originalType || '').toLowerCase()
  const inp = step.inputs as Record<string, unknown> | undefined
  const out = step.outputs as Record<string, unknown> | undefined
  if (type.includes('llm') || type.includes('agent')) {
    const text = (out?.text ?? out?.message ?? out?.result) as string | undefined
    if (typeof text === 'string' && text.trim()) return text.length > 200 ? text.slice(0, 200) + '…' : text
    const user = (inp?.user_message ?? inp?.query ?? inp?.message) as string | undefined
    if (typeof user === 'string') return `输入: ${user.slice(0, 150)}${user.length > 150 ? '…' : ''}`
  }
  if (type === 'end') {
    const t = (out?.text ?? out?.result ?? out?.message) as string | undefined
    return typeof t === 'string' ? (t.length > 200 ? t.slice(0, 200) + '…' : t) : ''
  }
  return ''
})

// Popover 稍详：元信息（耗时、Token）
const executionPopoverMeta = computed(() => {
  const step = props.data?.executionStep
  if (!step) return ''
  const meta = step.execution_metadata as Record<string, unknown> | undefined
  const parts: string[] = []
  if (step.elapsed_time != null) parts.push(`耗时 ${formatDurationSeconds(step.elapsed_time)}`)
  if (meta?.total_tokens != null) parts.push(`Token: ${meta.total_tokens}`)
  return parts.join(' · ')
})
</script>

<style scoped>
/* 类型色集中在图标上，边框用于表示选中和执行状态。 */
.output-fields {
  display:flex; gap:5px; max-height:60px; overflow:auto; flex-wrap:wrap; margin-top:9px;
}
.output-fields span {
  font-size:12px; padding:3px 7px; border:1px solid var(--practice-rule); color:var(--practice-accent);
  background:var(--practice-paper); border-radius:6px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;
  cursor:grab; max-width:100%;
}
.output-fields span:hover { background:var(--practice-soft); }
.custom-node {
  position: relative;
  width: 204px;
  box-sizing: border-box;
  border: 1px solid var(--workbench-node-border);
  border-radius: var(--node-card-radius);
  background: var(--node-card-bg);
  transition: border-color 150ms ease, box-shadow 150ms ease;
  box-shadow: var(--workbench-control-shadow);
}
.custom-node:hover {
  border-color: var(--workbench-connector);
  box-shadow: var(--portal-float-shadow);
}
.custom-node.is-selected {
  border-color: var(--student-accent);
  outline: 3px solid var(--portal-focus);
  outline-offset: 1px;
}
.node-header { display: flex; align-items: center; gap: 9px; padding: 12px; }
.node-icon {
  width: 32px; height: 32px; flex: none; border-radius: 9px; font-size: 17px;
  color: color-mix(in srgb, var(--node-ink) 72%, var(--student-text));
  background: color-mix(in srgb, var(--node-ink) 13%, var(--student-surface));
}
.node-heading { display: grid; gap: 2px; flex: 1; min-width: 0; }
.node-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--student-text); font-size: 14px; font-weight: 650; }
.node-type { color: var(--student-muted); font-size: 11px; line-height: 1.35; }
.node-breakpoint-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--status-fail-color); flex: none; }
.lock-icon { color: var(--student-muted); }
.node-body:not(:empty) { margin: 0 12px 10px; padding-top: 8px; border-top: 1px solid var(--student-border); }
.node-model-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  margin-bottom: 6px;
  max-width: 100%;
  box-sizing: border-box;
  overflow-wrap: anywhere;
  background: color-mix(in srgb, var(--portal-violet) 12%, var(--node-card-bg));
  color: color-mix(in srgb, var(--portal-violet) 88%, var(--student-text));
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
}
.node-model-badge-icon {
  font-size: 12px;
}

.node-prompt-preview {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--text-color);
  margin-bottom: 4px;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.node-prompt-preview-icon {
  font-size: 12px;
  color: var(--node-type-template-transform);
  flex-shrink: 0;
}

.node-desc {
  font-size: 12px;
  color: var(--text-color);
  line-height: 1.5;
}

.custom-node.execution-running { border-bottom: 3px solid var(--status-running-color); }
.custom-node.execution-success { border-bottom: 3px solid var(--status-success-color); }
.custom-node.execution-failed { border-bottom: 3px solid var(--status-fail-color); }

.node-exec-tag {
  margin-top: 8px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  cursor: default;
  transition: background 0.2s, color 0.2s;
}

.exec-tag--neutral { background: var(--status-default-bg); color: var(--student-muted); }
.exec-tag--running {
  background: color-mix(in srgb, var(--el-color-primary) 12%, transparent);
  color: var(--el-color-primary);
}

.exec-tag--ok {
  background: color-mix(in srgb, var(--status-success-color) 12%, transparent);
  color: var(--status-success-color);
}

.exec-tag--fail {
  background: color-mix(in srgb, var(--status-fail-color) 12%, transparent);
  color: var(--status-fail-color);
}

.exec-tag-spinner {
  width: 10px;
  height: 10px;
  border: 2px solid var(--el-color-primary-light-5);
  border-top-color: var(--el-color-primary);
  border-radius: 50%;
  animation: exec-spin 0.7s linear infinite;
}

@keyframes exec-spin {
  to { transform: rotate(360deg); }
}

.exec-tag-icon {
  font-size: 12px;
  flex-shrink: 0;
}
.exec-tag-icon--ok {
  color: var(--status-success-color);
}
.exec-tag-icon--fail {
  color: var(--status-fail-color);
}
.exec-tag-text {
  letter-spacing: 0.01em;
}

/* 输出插槽：圆角矩形凹槽感，悬停发光 */
.custom-source-handle {
  width: 20px;
  height: 20px;
  background: linear-gradient(145deg, #3b82f6, #2563eb);
  border: 2px solid var(--card-bg);
  border-radius: 6px;
  right: -10px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.2), 0 2px 6px rgba(59, 130, 246, 0.25);
  z-index: 10;
  opacity: 0;
}

/* 多出口节点保证足够高度，出口不重叠 */
.custom-node.has-multi-handles {
  min-height: var(--branch-height);
}
.custom-node.has-multi-handles .node-body {
  margin-right: 88px;
}

/* if-else handle：top 由内联样式直接指定，不受容器布局影响 */
.if-else-handle {
  transform: translateY(-50%);
  right: -10px;
  top: 50%; /* 被内联样式覆盖 */
}
.custom-node:hover .if-else-handle,
.custom-node.is-selected .if-else-handle {
  opacity: 1;
}

/* 标签层：绝对定位覆盖节点，pointer-events:none 不拦截交互 */
.branch-rules {
  min-height: calc(var(--branch-height) - 78px);
}
.branch-rule {
  position: absolute;
  left: 12px;
  right: 58px;
  transform: translateY(-50%);
  color: var(--student-text);
  font-size: 12px;
  line-height: 18px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.if-else-handle-labels {
  position: absolute;
  top: 0;
  right: 10px;
  bottom: 0;
  pointer-events: none;
  z-index: 5;
}
.if-else-handle-label {
  position: absolute;
  right: 0;
  transform: translateY(-50%);
  font-size: 10px;
  font-weight: 600;
  color: var(--el-color-primary);
  background: color-mix(in srgb, var(--el-color-primary) 15%, transparent);
  padding: 1px 5px;
  border-radius: 4px;
  white-space: nowrap;
  line-height: 1.6;
  max-width: 74px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.node-card-summary .agent-tools {
  color: var(--practice-deep);
  font-weight: 500;
}
.summary-detail-trigger {
  margin-left: 4px;
  font-size: 12px;
  color: var(--text-color-secondary);
  cursor: pointer;
  vertical-align: middle;
}
.summary-detail-trigger:hover {
  color: var(--text-color);
}

.if-else-branches,
.node-card-summary {
  margin-top: 6px;
}
.branch-line {
  font-size: 12px;
  color: var(--text-color-secondary);  line-height: 1.5;
  padding: 1px 0;
}
.branch-line:first-child {
  font-weight: 600;
  color: var(--text-color-secondary);}

/* 节点卡片摘要第一行：超出截断（分类名过长时不溢出） */
.node-card-summary > .branch-line {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.assigner-loop-summary {
  margin-top: 4px;
}
.assigner-loop-line {
  font-size: 11px;
  color: var(--text-color-secondary);  line-height: 1.6;
  font-family: ui-monospace, monospace;
}
.assigner-loop-line:not(:last-child) {
  margin-bottom: 2px;
}

/* 插槽式连接点：物理凹槽感 + 悬停/选中时发光（吸附提示） */
.custom-target-handle {
  width: 14px;
  height: 14px;
  background: linear-gradient(145deg, var(--el-border-color), var(--el-border-color-darker));
  left: -7px;
  border: 2px solid var(--card-bg);
  border-radius: 4px;
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, 0.08);
  opacity: 0;
  transition: opacity 0.2s, box-shadow 0.2s, border-color 0.2s;
}

/* 悬停或选中时显示手柄，插槽发光 */
.custom-node:hover .custom-source-handle,
.custom-node:hover .custom-target-handle,
.custom-node.is-selected .custom-source-handle,
.custom-node.is-selected .custom-target-handle {
  opacity: 1;
}

.custom-node:hover .custom-target-handle,
.custom-node.is-selected .custom-target-handle {
  box-shadow: inset 0 1px 2px rgba(0, 0, 0, 0.08), 0 0 10px -2px rgba(59, 130, 246, 0.4);
  border-color: var(--card-bg);
}

.custom-source-handle:hover {
  background: #2563eb;
  box-shadow: 0 0 12px -2px rgba(59, 130, 246, 0.5), 0 2px 4px rgba(59, 130, 246, 0.2);
}

.plus-icon {
  color: var(--card-bg);
  font-size: 10px;
}
/* ... 其余样式 ... */
/* 操作菜单 */
.node-actions button { font: inherit; border: 0; background: transparent; display: inline-flex; align-items: center; }
.more-btn:focus-visible { opacity: 1; }
.node-actions {
  position: relative;
  display: flex;
  align-items: center;
}

.more-btn {
  padding: 4px;
  border-radius: 4px;
  color: var(--text-color-secondary);
  cursor: pointer;
  transition: all 0.2s;
  opacity: 0;
}

.custom-node:hover .more-btn,
.custom-node.is-selected .more-btn,
.action-menu {
  opacity: 1;
}

.more-btn:hover {
  background: var(--el-fill-color-light);
  color: var(--text-color-secondary);}

.action-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1);
  border-radius: 6px;
  padding: 4px;
  min-width: 100px;
  z-index: 20;
  animation: slideIn 0.1s ease-out;
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  font-size: 12px;
  color: var(--text-color-secondary);  cursor: pointer;
  border-radius: 4px;
  transition: background 0.1s;
}

.menu-item:hover {
  background: var(--el-fill-color-light);
}

.menu-item.delete:hover {
  background: color-mix(in srgb, var(--status-fail-color) 12%, transparent);
  color: var(--status-fail-color);
}

@keyframes slideIn {
  from { opacity: 0; transform: translateY(-4px); }
  to { opacity: 1; transform: translateY(0); }
}
</style>

<style>
.custom-node-exec-popover .popover-line {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);  margin-bottom: 6px;
}
.custom-node-exec-popover .popover-block {
  font-size: 12px;
  color: var(--text-color-secondary);  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
  margin-bottom: 6px;
}
.custom-node-exec-popover .popover-meta {
  font-size: 11px;
  color: var(--text-color-secondary);
}
.node-summary-detail-popover .branch-line,
.node-summary-detail-popover .assigner-loop-line {
  font-size: 12px;
  color: var(--text-color-secondary);  line-height: 1.5;
  padding: 2px 0;
}
</style>
