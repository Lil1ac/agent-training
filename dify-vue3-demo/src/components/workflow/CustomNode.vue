<template>
  <div
    class="custom-node"
    :class="{
      'is-selected': selected,
      'is-locked': isLocked,
      'has-execution': !!data.executionStep,
      'execution-running': isExecutionRunning,
      'execution-success': isExecutionSuccess,
      'execution-failed': isExecutionFailed
    }"
    @mouseleave="onMouseLeave"
  >
    <Handle id="target" type="target" :position="Position.Left" class="custom-target-handle" />
    <!-- 数据流状态条：运行中/成功/失败 -->
    <div v-if="data.executionStep" class="node-flow-bar" :class="flowBarClass" />
    <div class="node-header" :class="headerTypeClass">
      <el-icon class="node-icon" :class="iconTypeClass"><component :is="getIcon(normalizedType)" /></el-icon>
      <span class="node-title">{{ data.label }}</span>
      <el-icon v-if="isLocked" class="lock-icon"><Lock /></el-icon>
      
      <!-- 操作菜单：如果有可用操作则始终渲染 -->
      <div v-if="hasActions" class="node-actions">
         <el-icon class="more-btn" @click.stop="toggleMenu"><MoreFilled /></el-icon>
         
         <!-- 下拉菜单 -->
         <div v-if="showMenu" class="action-menu" @click.stop>
            <div v-if="canDelete" class="menu-item delete" @click="onDelete">
               <el-icon><Delete /></el-icon>
               <span>删除</span>
            </div>
         </div>
      </div>
    </div>
    
    <div class="node-body">
      <div class="node-type">{{ data.originalType }}</div>
      <div class="node-desc" v-if="data.desc">{{ data.desc }}</div>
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

    <Handle id="source" type="source" :position="Position.Right" class="custom-source-handle">
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { Lock, User, VideoPlay, Setting, ChatDotRound, MoreFilled, Plus, Delete, Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { useTaskStore } from '@/stores/taskStore'
import { formatDurationSeconds } from '@/utils/executionTraceFormat'

const props = defineProps<{
  id: string
  data: any
  selected: boolean
  stepPolicy?: any
}>()

const showMenu = ref(false)
const { removeNodes } = useVueFlow()
const { canDeleteNode } = useWorkflowPermission()
const taskStore = useTaskStore()

const isProtectedNode = computed(() => {
  const type = props.data?.originalType || props.data?.type
  return type === 'start' || type === 'end'
})

const canDeleteByStep = computed(() => {
  if (!props.stepPolicy) return true
  if (props.stepPolicy.allowDeleteNode === undefined) return true
  return Boolean(props.stepPolicy.allowDeleteNode)
})

const isLocked = computed(() => {
  if (taskStore.stepPolicy && taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(props.id)) return true
  const policy = props.stepPolicy
  if (policy?.allowEditNodeIds?.length && !policy.allowEditNodeIds.includes(props.id)) return true
  return taskStore.graphConfig?.nodes?.[props.id]?.lockPosition === true
})

/** 仅在有 stepPolicy（学生标准演练）时禁止删开始/结束节点；模板配置下可删 */
const canDelete = computed(() => {
  if (!canDeleteByStep.value) return false
  if (props.stepPolicy && isProtectedNode.value) return false
  return canDeleteNode(props.id)
})

const hasActions = computed(() => {
  // 检查是否有可用操作。当前只有“删除”是一个操作。
  // 如果稍后添加“复制”或其他操作，将它们包含在这里。
  return canDelete.value
})

const onDelete = () => {
  if (!canDeleteByStep.value) {
    ElMessage.warning('本步骤不允许删除节点')
    showMenu.value = false
    return
  }
  if (props.stepPolicy && isProtectedNode.value) {
    ElMessage.warning('模板节点不允许删除')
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

/** 规范化类型为 CSS 可用的 class（连字符、小写），避免 undefined/下划线导致样式失效 */
const normalizedType = computed(() => {
  const t = (props.data?.originalType ?? props.data?.type ?? 'default').toString().trim().toLowerCase()
  return t ? t.replace(/_/g, '-') : 'default'
})

const headerTypeClass = computed(() => `type-${normalizedType.value}`)
const iconTypeClass = computed(() => `icon-${normalizedType.value}`)

const getIcon = (type: string) => {
  switch (type) {
    case 'start': return User
    case 'end': return VideoPlay
    case 'llm': return ChatDotRound
    case 'agent': return ChatDotRound
    case 'knowledge-retrieval': return Search
    default: return Setting
  }
}

const step = computed(() => props.data?.executionStep)

const isExecutionRunning = computed(() => step.value?.event === 'node_started')
const isExecutionSuccess = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'SUCCEEDED' || s === 'SUCCESS' || s === 'COMPLETED'
})
const isExecutionFailed = computed(() => {
  const s = String(step.value?.status || '').toUpperCase()
  return s === 'FAILED' || s === 'ERROR' || s === 'STOPPED'
})

const flowBarClass = computed(() => {
  if (isExecutionRunning.value) return 'node-flow-bar--running'
  if (isExecutionFailed.value) return 'node-flow-bar--failed'
  return 'node-flow-bar--success'
})

const execTagClass = computed(() => {
  if (isExecutionRunning.value) return 'exec-tag--running'
  if (isExecutionFailed.value) return 'exec-tag--fail'
  return 'exec-tag--ok'
})

const execTagLabel = computed(() => {
  if (isExecutionRunning.value) return '处理中...'
  if (isExecutionFailed.value) return '✗ 失败'
  const type = (step.value?.node_type || props.data?.originalType || '').toLowerCase()
  if (type === 'start') return '已输入'
  if (type === 'end') return '已完成'
  const elapsed = step.value?.elapsed_time
  if (elapsed != null) return `✓ ${formatDurationSeconds(Number(elapsed))}`
  return '✓ 完成'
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
.custom-node {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  width: 200px;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
  position: relative;
}

.custom-node:hover {
  box-shadow: 0 10px 15px -3px rgba(0, 0, 0, 0.1), 0 4px 6px -2px rgba(0, 0, 0, 0.05);
  transform: translateY(-2px);
}

.custom-node.is-selected {
  border-color: #3b82f6;
  box-shadow: 0 0 0 2px rgba(59, 130, 246, 0.3);
}

.custom-node.is-locked {
  background: #f8fafc;
  border-color: #e2e8f0;
}

.node-header {
  padding: 10px 14px;
  border-bottom: 1px solid rgba(0,0,0,0.05);
  display: flex;
  align-items: center;
  gap: 8px;
  background: linear-gradient(to bottom, #ffffff, #f8fafc);
  border-radius: 12px 12px 0 0;
  transition: background 0.3s;
}

/* Node Types Coloring - 按类型区分卡片头部颜色 */
.node-header.type-start { background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%); color: #1d4ed8; }
.node-header.type-end { background: linear-gradient(135deg, #fff1f2 0%, #ffe4e6 100%); color: #be123c; }
.node-header.type-llm { background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%); color: #6d28d9; }
.node-header.type-agent { background: linear-gradient(135deg, #ecfeff 0%, #cffafe 100%); color: #0e7490; }
.node-header.type-tool { background: linear-gradient(135deg, #f0fdf4 0%, #dcfce7 100%); color: #15803d; }
.node-header.type-knowledge-retrieval { background: linear-gradient(135deg, #ecfdf5 0%, #d1fae5 100%); color: #059669; }
.node-header.type-code { background: linear-gradient(135deg, #fefce8 0%, #fef9c3 100%); color: #a16207; }
.node-header.type-http-request { background: linear-gradient(135deg, #fff7ed 0%, #ffedd5 100%); color: #c2410c; }
.node-header.type-question-classifier { background: linear-gradient(135deg, #faf5ff 0%, #f3e8ff 100%); color: #7e22ce; }
.node-header.type-if-else { background: linear-gradient(135deg, #f0f9ff 0%, #e0f2fe 100%); color: #0369a1; }
.node-header.type-template-transform { background: linear-gradient(135deg, #f8fafc 0%, #f1f5f9 100%); color: #475569; }
.node-header.type-default { background: linear-gradient(135deg, #f8fafc 0%, #f1f5f9 100%); color: #64748b; }

.node-icon {
  font-size: 16px;
  padding: 4px;
  border-radius: 6px;
  background: rgba(255,255,255,0.6);
}
.icon-start { color: #2563eb; }
.icon-end { color: #e11d48; }
.icon-llm { color: #7c3aed; }
.icon-agent { color: #0891b2; }
.icon-knowledge-retrieval { color: #059669; }
.icon-code { color: #a16207; }
.icon-http-request { color: #c2410c; }
.icon-question-classifier { color: #7e22ce; }
.icon-if-else { color: #0369a1; }
.icon-template-transform { color: #475569; }
.icon-default { color: #64748b; }

/* 仅在节点运行时展示动效（execution-running） */
.custom-node.execution-running .icon-llm {
  animation: node-icon-brain-pulse 2s ease-in-out infinite;
}

.custom-node.execution-running .icon-knowledge-retrieval {
  animation: node-icon-magnifier-pulse 1.8s ease-in-out infinite;
}

@keyframes node-icon-brain-pulse {
  0%, 100% { opacity: 1; transform: scale(1); filter: drop-shadow(0 0 0 rgba(124, 58, 237, 0)); }
  50% { opacity: 0.9; transform: scale(1.08); filter: drop-shadow(0 0 6px rgba(124, 58, 237, 0.4)); }
}

@keyframes node-icon-magnifier-pulse {
  0%, 100% { opacity: 1; transform: scale(1) rotate(0deg); }
  50% { opacity: 0.95; transform: scale(1.06) rotate(2deg); }
}

.node-title {
  font-weight: 600;
  font-size: 13px;
  color: #334155;
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.node-body {
  padding: 12px 14px;
  background: #ffffff;
  border-radius: 0 0 12px 12px;
}

.node-type {
  font-size: 10px;
  color: #94a3b8;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 6px;
  font-weight: 600;
}

.node-desc {
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
}

/* 数据流状态条（左侧色条） */
.node-flow-bar {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  border-radius: 12px 0 0 12px;
  pointer-events: none;
}
.node-flow-bar--running {
  background: linear-gradient(180deg, #3b82f6, #60a5fa);
  animation: flow-bar-pulse 1s ease-in-out infinite;
}
.node-flow-bar--success {
  background: linear-gradient(180deg, #22c55e, #4ade80);
}
.node-flow-bar--failed {
  background: linear-gradient(180deg, #ef4444, #f87171);
}
@keyframes flow-bar-pulse {
  50% { opacity: 0.7; }
}

.custom-node.has-execution {
  padding-left: 2px;
}
.custom-node.execution-running {
  box-shadow: 0 0 0 1px rgba(59, 130, 246, 0.35), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.custom-node.execution-success {
  box-shadow: 0 0 0 1px rgba(34, 197, 94, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.custom-node.execution-failed {
  box-shadow: 0 0 0 1px rgba(239, 68, 68, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}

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

.exec-tag--running {
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  color: #1d4ed8;
}

.exec-tag--ok {
  background: #ecfdf5;
  color: #047857;
}

.exec-tag--fail {
  background: #fef2f2;
  color: #dc2626;
}

.exec-tag-spinner {
  width: 10px;
  height: 10px;
  border: 2px solid #93c5fd;
  border-top-color: #1d4ed8;
  border-radius: 50%;
  animation: exec-spin 0.7s linear infinite;
}

@keyframes exec-spin {
  to { transform: rotate(360deg); }
}

.exec-tag-text {
  letter-spacing: 0.01em;
}

/* 手柄样式 */
.custom-source-handle {
  width: 16px;
  height: 16px;
  background: #3b82f6;
  border: 2px solid #ffffff;
  border-radius: 50%;
  right: -8px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  box-shadow: 0 2px 4px rgba(59, 130, 246, 0.3);
  z-index: 10;
  opacity: 0; /* 默认隐藏 */
}

.custom-target-handle {
  width: 10px;
  height: 10px;
  background: #cbd5e1;
  left: -5px;
  border: 2px solid white;
  opacity: 0; /* 默认隐藏 */
  transition: opacity 0.2s;
}

/* 悬停或选中时显示手柄 */
.custom-node:hover .custom-source-handle,
.custom-node:hover .custom-target-handle,
.custom-node.is-selected .custom-source-handle,
.custom-node.is-selected .custom-target-handle {
  opacity: 1;
}

.custom-source-handle:hover {
  background: #2563eb;
  /* 移除宽度高度变化，防止动画过大 */
}

.plus-icon {
  color: white;
  font-size: 10px;
}
/* ... 其余样式 ... */
/* 操作菜单 */
.node-actions {
  position: relative;
  display: flex;
  align-items: center;
}

.more-btn {
  padding: 4px;
  border-radius: 4px;
  color: #94a3b8;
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
  background: #f1f5f9;
  color: #475569;
}

.action-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: white;
  border: 1px solid #e2e8f0;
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
  color: #475569;
  cursor: pointer;
  border-radius: 4px;
  transition: background 0.1s;
}

.menu-item:hover {
  background: #f1f5f9;
}

.menu-item.delete:hover {
  background: #fef2f2;
  color: #ef4444;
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
  color: #334155;
  margin-bottom: 6px;
}
.custom-node-exec-popover .popover-block {
  font-size: 12px;
  color: #475569;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
  margin-bottom: 6px;
}
.custom-node-exec-popover .popover-meta {
  font-size: 11px;
  color: #94a3b8;
}
</style>
