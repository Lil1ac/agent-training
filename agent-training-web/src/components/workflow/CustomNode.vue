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
    @mouseleave="onMouseLeave"
  >
    <Handle id="target" type="target" :position="Position.Left" class="custom-target-handle" />
    <div class="node-header" :class="headerTypeClass">
      <el-icon class="node-icon" :class="iconTypeClass"><component :is="getIcon(normalizedType)" /></el-icon>
      <span class="node-title">{{ data.label }}</span>
      <span v-if="isBreakpoint" class="node-breakpoint-dot" title="断点" />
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
      <div class="node-type">{{ nodeTypeLabel }}</div>
      <!-- LLM：模型徽章 -->
      <div v-if="normalizedType === 'llm' && llmModelLabel" class="node-model-badge">
        <el-icon class="node-model-badge-icon"><ChatDotRound /></el-icon>
        <span>{{ llmModelLabel }}</span>
      </div>
      <!-- 模板/Prompt 节点：一行预览（点击节点打开配置） -->
      <div v-else-if="normalizedType === 'template-transform' && promptPreviewText" class="node-prompt-preview" :title="'点击节点编辑'">
        <el-icon class="node-prompt-preview-icon"><Document /></el-icon>
        <span>{{ promptPreviewText }}</span>
      </div>
      <!-- if-else：画布上仅展示第一行，多行时完整内容放 hover Popover -->
      <template v-if="normalizedType === 'if-else' && ifElseBranchSummary.length">
        <div class="node-desc if-else-branches">
          <div class="branch-line">{{ ifElseBranchSummary[0] }}</div>
          <el-popover v-if="ifElseBranchSummary.length > 1" placement="top" :width="260" trigger="hover" popper-class="node-summary-detail-popover">
            <template #reference>
              <span class="summary-detail-trigger" title="查看详情">…</span>
            </template>
            <div v-for="(line, i) in ifElseBranchSummary" :key="i" class="branch-line">{{ line }}</div>
          </el-popover>
        </div>
      </template>
      <!-- question-classifier：画布上仅展示第一行，多行时完整内容放 hover Popover -->
      <template v-else-if="normalizedType === 'question-classifier' && questionClassifierSummary.length">
        <div class="node-desc if-else-branches">
          <div class="branch-line">{{ questionClassifierSummary[0] }}</div>
          <el-popover v-if="questionClassifierSummary.length > 1" placement="top" :width="260" trigger="hover" popper-class="node-summary-detail-popover">
            <template #reference>
              <span class="summary-detail-trigger" title="查看详情">…</span>
            </template>
            <div v-for="(name, i) in questionClassifierSummary" :key="i" class="branch-line">{{ name }}</div>
          </el-popover>
        </div>
      </template>
      <!-- 变量赋值/assigner：在循环内时仅展示第一行，多行时完整内容放 hover Popover -->
      <template v-else-if="normalizedType === 'assigner' && assignerInLoopSummary.length">
        <div class="node-desc assigner-loop-summary">
          <div class="assigner-loop-line">{{ assignerInLoopSummary[0] }}</div>
          <el-popover v-if="assignerInLoopSummary.length > 1" placement="top" :width="280" trigger="hover" popper-class="node-summary-detail-popover">
            <template #reference>
              <span class="summary-detail-trigger" title="查看详情">…</span>
            </template>
            <div v-for="(line, i) in assignerInLoopSummary" :key="i" class="assigner-loop-line">{{ line }}</div>
          </el-popover>
        </div>
      </template>
      <!-- 各节点类型画布 card 摘要：仅展示第一行，多行时完整内容放 hover Popover（LLM/template 已用徽章/预览） -->
      <template v-else-if="nodeCardSummaryLines.length && normalizedType !== 'llm' && normalizedType !== 'template-transform'">
        <div class="node-desc node-card-summary">
          <div class="branch-line">{{ nodeCardSummaryLines[0] }}</div>
          <el-popover v-if="nodeCardSummaryLines.length > 1" placement="top" :width="260" trigger="hover" popper-class="node-summary-detail-popover">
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
                <el-icon v-else class="exec-tag-icon exec-tag-icon--ok"><CircleCheck /></el-icon>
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

    <!-- 多出口（if-else / question-classifier）：handle 直接带 top 内联样式 -->
    <template v-if="showMultiSourceHandles">
      <!-- 标签层：纯展示，不影响 handle 布局 -->
      <div class="if-else-handle-labels" aria-hidden="true">
        <div
          v-for="(h, idx) in sourceHandles"
          :key="`lbl-${h.id}`"
          class="if-else-handle-label"
          :style="{ top: handleTopPct(idx, sourceHandles.length) }"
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
        :style="{ top: handleTopPct(idx, sourceHandles.length) }"
      />
    </template>
    <Handle
      v-else
      id="source"
      type="source"
      :position="Position.Right"
      class="custom-source-handle"
    >
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
 import { Lock, MoreFilled, Plus, Delete, CircleCheck, CircleClose, ChatDotRound, Document } from '@element-plus/icons-vue'
import { getIcon, getNodeTypeLabel } from './nodes'
import { getToolDisplayLabel } from './tools'
import { ElMessage } from 'element-plus'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { useTaskStore } from '@/stores/taskStore'
import { formatDurationSeconds } from '@/utils/executionTraceFormat'

const props = withDefaults(
  defineProps<{
    id: string
    data: any
    selected: boolean
    stepPolicy?: any
    breakpointNodeIds?: string[]
  }>(),
  { breakpointNodeIds: () => [] }
)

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

const isBreakpoint = computed(() => (props.breakpointNodeIds || []).includes(props.id))

const isLocked = computed(() => {
  if (taskStore.stepPolicy && taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(props.id)) return true
  const policy = props.stepPolicy
  if (policy?.allowEditNodeIds?.length && !policy.allowEditNodeIds.includes(props.id)) return true
  return taskStore.graphConfig?.nodes?.[props.id]?.lockPosition === true
})

/** 标准模式：本步添加的节点可删——包括本次会话刚加的（addedNodes）或本步目标节点（targetNodeId，保存后已并入原图）；非标准模式看 canDeleteByStep。 */
const canDelete = computed(() => {
  if (props.stepPolicy && isProtectedNode.value) return false
  if (props.stepPolicy) {
    const added = taskStore.addedNodes || []
    if (added.some((n: any) => n.id === props.id)) return true
    const policy = props.stepPolicy
    if (policy.targetNodeId && String(policy.targetNodeId) === String(props.id) && policy.allowDeleteNode !== false) return true
    return false
  }
  return canDeleteByStep.value && canDeleteNode(props.id)
})

const hasActions = computed(() => {
  // 检查是否有可用操作。当前只有“删除”是一个操作。
  // 如果稍后添加“复制”或其他操作，将它们包含在这里。
  return canDelete.value
})

const onDelete = () => {
  if (props.stepPolicy && isProtectedNode.value) {
    ElMessage.warning('模板节点不允许删除')
    showMenu.value = false
    return
  }
  if (props.stepPolicy) {
    removeNodes([props.id])
    showMenu.value = false
    return
  }
  if (!canDeleteByStep.value) {
    ElMessage.warning('本步骤不允许删除节点')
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

/** 多出口垂直位置百分比字符串，直接用于 Handle 的 top 内联样式 */
function handleTopPct(index: number, total: number): string {
  if (total <= 0) return '50%'
  const pct = ((index + 1) / (total + 1)) * 100
  return `${pct.toFixed(1)}%`
}

/** 多分支节点出口：if-else 为 IF/ELIF/ELSE，question-classifier 为每个分类一个出口（id=class.id） */
const sourceHandles = computed(() => {
  if (normalizedType.value === 'question-classifier') {
    const classes = props.data?.classes
    if (!Array.isArray(classes) || classes.length === 0) return []
    return classes.map((c: { id?: string; name?: string }) => ({
      id: c.id || '',
      label: (c.name || '').trim() || '—'
    })).filter((h: { id: string }) => h.id)
  }
  if (normalizedType.value !== 'if-else') return []
  const cases = props.data?.cases
  if (!Array.isArray(cases) || cases.length === 0) {
    return [{ id: 'true', label: 'IF' }, { id: 'false', label: 'ELSE' }]
  }
  const list: { id: string; label: string }[] = cases.map((c: { case_id?: string }, idx: number) => ({
    id: idx === 0 ? 'true' : (c.case_id || 'true'),
    label: idx === 0 ? 'IF' : `ELIF ${idx}`
  }))
  list.push({ id: 'false', label: 'ELSE' })
  return list.sort((a, b) => {
    if (a.id === 'true') return -1
    if (b.id === 'true') return 1
    if (a.id === 'false') return 1
    if (b.id === 'false') return -1
    return 0
  })
})

/** 是否展示多出口（if-else 至少 2 个，question-classifier 至少 1 个分类） */
const showMultiSourceHandles = computed(() => {
  const n = sourceHandles.value.length
  if (normalizedType.value === 'if-else') return n > 1
  if (normalizedType.value === 'question-classifier') return n > 0
  return false
})

const nodeTypeLabel = computed(() => (getNodeTypeLabel(normalizedType.value) || props.data?.originalType) ?? '')

/** question-classifier 画布摘要：分类名称列表 */
const questionClassifierSummary = computed(() => {
  if (normalizedType.value !== 'question-classifier') return []
  const classes = props.data?.classes
  if (!Array.isArray(classes)) return []
  return classes.map((c: { name?: string }) => (c.name || '').trim() || '—')
})

/** 变量赋值节点在循环内时的画布摘要：∞循环/变量 操作 值（与 Dify 前端一致） */
const assignerInLoopSummary = computed(() => {
  const type = normalizedType.value
  if (type !== 'assigner') return []
  if (!props.data?.loop_id) return []
  const items = props.data?.items ?? props.data?.variables ?? []
  if (!Array.isArray(items) || items.length === 0) return []
  const prefix = '∞循环'
  return items.slice(0, 6).map((item: any) => {
    const varName = Array.isArray(item.variable_selector) && item.variable_selector[1] != null
      ? String(item.variable_selector[1]).trim()
      : (item.variable ?? '—')
    const op = item.operation === 'add' ? '+=' : (item.write_mode === 'over-write' ? '覆盖' : (item.operation || '='))
    const val = (item.value ?? '').toString().trim()
    return `${prefix}/${varName} ${op}${val ? ` ${val}` : ''}`
  })
})

/** if-else 节点在画布上的分支摘要 */
const ifElseBranchSummary = computed(() => {
  if (normalizedType.value !== 'if-else') return []
  const cases = props.data?.cases
  if (!Array.isArray(cases) || cases.length === 0) return ['IF —', 'ELSE']
  const lines: string[] = []
  cases.forEach((c: { conditions?: Array<{ variable_selector?: string[]; comparison_operator?: string; value?: string }> }, idx: number) => {
    const tag = idx === 0 ? 'IF' : `ELIF ${idx}`
    const conds = c.conditions || []
    const text = conds.length
      ? conds.map((cond: { variable_selector?: string[]; comparison_operator?: string; value?: string }) => {
          const varName = Array.isArray(cond.variable_selector) && cond.variable_selector.length >= 2
            ? String(cond.variable_selector[1]).trim() || '?'
            : '?'
          const op = cond.comparison_operator || 'is'
          const val = (cond.value ?? '').toString().trim()
          return val ? `${varName} ${op} ${val}` : `${varName} ${op}`
        }).join(', ')
      : '—'
    lines.push(`${tag} ${text}`.trim())
  })
  lines.push('ELSE')
  return lines
})

/** LLM 节点：模型名（用于徽章展示），支持 data.model 为字符串或对象 { name } */
const llmModelLabel = computed(() => {
  if (normalizedType.value !== 'llm') return ''
  const m = props.data?.model
  return (typeof m === 'string' ? m : m?.name) || '未选模型'
})

/** 模板/Prompt 类节点：前 20 字预览（用于微缩展示） */
const promptPreviewText = computed(() => {
  const type = normalizedType.value
  const d = props.data || {}
  const raw = type === 'template-transform' ? (d.template ?? '') : (d.prompt ?? d.system_message ?? '')
  const str = typeof raw === 'string' ? raw.trim() : ''
  if (str.length <= 24) return str || '点击编辑'
  return str.slice(0, 24) + '…'
})

/** 各节点类型画布 card 摘要（返回一行或多行，无摘要时为空数组） */
const nodeCardSummaryLines = computed((): string[] => {
  const type = normalizedType.value
  const d = props.data || {}
  switch (type) {
    case 'start': {
      const vars = d.variables
      if (Array.isArray(vars) && vars.length > 0) {
        const names = vars.map((v: any) => (v.variable || v.label || '').trim()).filter(Boolean)
        return names.length ? [names.join(', ')] : ['用户输入']
      }
      return ['用户输入']
    }
    case 'end': {
      const outs = d.outputs
      if (Array.isArray(outs) && outs.length > 0) {
        const names = outs.map((o: any) => (o.variable ?? o.value_variable ?? o).toString?.() ?? String(o)).filter(Boolean)
        return names.length ? [names.join(', ')] : []
      }
      return []
    }
    case 'llm': {
      const model = d.model
      const modelLabel = typeof model === 'string' ? model : model?.name
      return modelLabel ? [modelLabel] : []
    }
    case 'agent': {
      const ap = d.agent_parameters || {}
      const toolsVal = ap.tools?.value ?? d.tools ?? []
      const toolsList = Array.isArray(toolsVal) ? toolsVal : []
      const lines: string[] = []
      toolsList.forEach((tool: any, idx: number) => {
        const name =
          getToolDisplayLabel(tool?.provider_name ?? '', tool?.tool_name ?? '') ||
          tool?.tool_label ||
          tool?.tool_name ||
          ''
        lines.push(name ? name : `工具 ${idx + 1}`)
      })
      return lines
    }
    case 'knowledge-retrieval': {
      const mode = d.retrieval_mode || 'multiple'
      const ids = d.dataset_ids ?? []
      const n = Array.isArray(ids) ? ids.length : 0
      const modeLabel = mode === 'multiple' ? '多路召回' : '单路'
      return [`${modeLabel}${n > 0 ? ` · ${n} 个知识库` : ''}`.trim()]
    }
    case 'code': {
      const lang = d.code_language || 'python3'
      const out = d.outputs
      const keys = out && typeof out === 'object' && !Array.isArray(out) ? Object.keys(out) : []
      const keyStr = keys.length ? keys.join(', ') : ''
      return keyStr ? [`${lang} · ${keyStr}`] : [lang]
    }
    case 'http-request': {
      const method = (d.method || 'GET').toUpperCase()
      const url = (d.url || '').toString().trim()
      const short = url.length > 30 ? url.slice(0, 30) + '…' : url
      return short ? [`${method} ${short}`] : [method]
    }
    case 'template-transform':
      return ['模板转换']
    case 'tool': {
      const label = getToolDisplayLabel(d.provider_name ?? '', d.tool_name ?? '') ?? d.tool_label ?? d.tool_name ?? d.name ?? d.provider ?? ''
      return typeof label === 'string' && label ? [label] : []
    }
    case 'variable-aggregator': {
      const outType = d.output_type || 'string'
      const vars = d.variables ?? []
      const n = Array.isArray(vars) ? vars.length : 0
      return [`${outType} · ${n} 项`]
    }
    case 'parameter-extractor': {
      const params = d.parameters ?? []
      if (!Array.isArray(params) || params.length === 0) return []
      const names = params.map((p: any) => (p.name ?? '').toString().trim()).filter(Boolean)
      return names.length ? [names.join(', ')] : []
    }
    case 'document-extractor':
      return ['文档解析']
    case 'list-operator': {
      const op = d.operation || 'get'
      return [String(op)]
    }
    case 'loop': {
      const vars = d.loop_variables ?? []
      if (!Array.isArray(vars) || vars.length === 0) return []
      const labels = vars.map((v: any) => (v.label ?? '').toString().trim()).filter(Boolean)
      return labels.length ? [labels.join(', ')] : []
    }
    case 'iteration':
      return ['迭代']
    case 'answer': {
      const vars = d.variables ?? []
      if (Array.isArray(vars) && vars.length > 0) {
        const names = vars.map((v: any) => (v.variable ?? v.label ?? '').toString().trim()).filter(Boolean)
        return names.length ? ['直接回复 · ' + names.join(', ')] : ['直接回复']
      }
      return ['直接回复']
    }
    default:
      return []
  }
})

const headerTypeClass = computed(() => `type-${normalizedType.value}`)
const iconTypeClass = computed(() => `icon-${normalizedType.value}`)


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

const execTagClass = computed(() => {
  if (isExecutionRunning.value) return 'exec-tag--running'
  if (isExecutionFailed.value) return 'exec-tag--fail'
  return 'exec-tag--ok'
})

const execTagLabel = computed(() => {
  if (isExecutionRunning.value) return '处理中...'
  if (isExecutionFailed.value) return '失败'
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
/* 智能实验室风格：毛玻璃 + 环境光阴影 + 类型荧光边 */
.custom-node {
  background: var(--node-card-bg);
  border: 1px solid var(--node-card-border);
  border-radius: var(--node-card-radius);
  width: 200px;
  box-shadow: var(--card-shadow);
  transition: border-color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease;
  position: relative;
}

.custom-node:hover {
  border-color: var(--primary-border);
  box-shadow: var(--card-shadow-hover);
}

.custom-node.is-selected {
  border-color: rgba(59, 130, 246, 0.6);
  box-shadow:
    0 8px 16px -2px rgba(0, 0, 0, 0.08),
    0 0 0 2px rgba(59, 130, 246, 0.25),
    0 0 20px -4px rgba(59, 130, 246, 0.2);
}

.custom-node.is-locked {
  background: color-mix(in srgb, var(--card-bg) 85%, transparent);
  border-color: var(--card-border);
}

/* 类型荧光边（与 header 类型色一致，弱发光） */
.custom-node .node-header.type-start { box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-start) 35%, transparent); }
.custom-node .node-header.type-end { box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-end) 35%, transparent); }
.custom-node .node-header.type-llm { box-shadow: 0 0 14px -2px color-mix(in srgb, var(--node-type-llm) 40%, transparent); }
.custom-node .node-header.type-agent { box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-agent) 35%, transparent); }
.custom-node .node-header.type-tool { box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-tool) 35%, transparent); }
.custom-node .node-header.type-knowledge-retrieval { box-shadow: 0 0 12px -2px color-mix(in srgb, var(--node-type-knowledge-retrieval) 35%, transparent); }

.node-header {
  padding: 10px 14px;
  border-bottom: 1px solid var(--card-border);
  display: flex;
  align-items: center;
  gap: 8px;
  background: var(--node-card-head-bg);
  border-radius: var(--node-card-radius) var(--node-card-radius) 0 0;
  transition: background 0.3s;
}

/* 节点类型主题色（与 style.css / 执行流 / 卡片统一，左侧色条 + 头部渐变，略提高白色占比使更柔和） */
.node-header[class*="type-"] { border-left: 3px solid var(--node-type-generic); }
.node-header.type-start { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-start) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-start) 6%, var(--node-card-bg))); color: var(--node-type-start); border-left-color: var(--node-type-start); }
.node-header.type-end { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-end) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-end) 6%, var(--node-card-bg))); color: var(--node-type-end); border-left-color: var(--node-type-end); }
.node-header.type-llm { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-llm) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-llm) 6%, var(--node-card-bg))); color: var(--node-type-llm); border-left-color: var(--node-type-llm); }
.node-header.type-agent { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-agent) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-agent) 6%, var(--node-card-bg))); color: var(--node-type-agent); border-left-color: var(--node-type-agent); }
.node-header.type-tool { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-tool) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-tool) 6%, var(--node-card-bg))); color: var(--node-type-tool); border-left-color: var(--node-type-tool); }
.node-header.type-knowledge-retrieval { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-knowledge-retrieval) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-knowledge-retrieval) 6%, var(--node-card-bg))); color: var(--node-type-knowledge-retrieval); border-left-color: var(--node-type-knowledge-retrieval); }
.node-header.type-template-transform { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-template-transform) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-template-transform) 6%, var(--node-card-bg))); color: var(--node-type-template-transform); border-left-color: var(--node-type-template-transform); }
.node-header.type-if-else { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-if-else) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-if-else) 6%, var(--node-card-bg))); color: var(--node-type-if-else); border-left-color: var(--node-type-if-else); }
.node-header.type-code { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-code) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-code) 6%, var(--node-card-bg))); color: var(--node-type-code); border-left-color: var(--node-type-code); }
.node-header.type-http-request { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-http-request) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-http-request) 6%, var(--node-card-bg))); color: var(--node-type-http-request); border-left-color: var(--node-type-http-request); }
.node-header.type-question-classifier { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-question-classifier) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-question-classifier) 6%, var(--node-card-bg))); color: var(--node-type-question-classifier); border-left-color: var(--node-type-question-classifier); }
.node-header.type-variable-aggregator { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-variable-aggregator) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-variable-aggregator) 6%, var(--node-card-bg))); color: var(--node-type-variable-aggregator); border-left-color: var(--node-type-variable-aggregator); }
.node-header.type-variable-assigner { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-variable-assigner) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-variable-assigner) 6%, var(--node-card-bg))); color: var(--node-type-variable-assigner); border-left-color: var(--node-type-variable-assigner); }
.node-header.type-assigner { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-assigner) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-assigner) 6%, var(--node-card-bg))); color: var(--node-type-assigner); border-left-color: var(--node-type-assigner); }
.node-header.type-loop { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-loop) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-loop) 6%, var(--node-card-bg))); color: var(--node-type-loop); border-left-color: var(--node-type-loop); }
.node-header.type-loop-start { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-loop-start) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-loop-start) 6%, var(--node-card-bg))); color: var(--node-type-loop-start); border-left-color: var(--node-type-loop-start); }
.node-header.type-loop-end { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-loop-end) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-loop-end) 6%, var(--node-card-bg))); color: var(--node-type-loop-end); border-left-color: var(--node-type-loop-end); }
.node-header.type-iteration { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-iteration) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-iteration) 6%, var(--node-card-bg))); color: var(--node-type-iteration); border-left-color: var(--node-type-iteration); }
.node-header.type-iteration-start { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-iteration-start) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-iteration-start) 6%, var(--node-card-bg))); color: var(--node-type-iteration-start); border-left-color: var(--node-type-iteration-start); }
.node-header.type-parameter-extractor { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-parameter-extractor) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-parameter-extractor) 6%, var(--node-card-bg))); color: var(--node-type-parameter-extractor); border-left-color: var(--node-type-parameter-extractor); }
.node-header.type-document-extractor { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-document-extractor) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-document-extractor) 6%, var(--node-card-bg))); color: var(--node-type-document-extractor); border-left-color: var(--node-type-document-extractor); }
.node-header.type-list-operator { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-list-operator) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-list-operator) 6%, var(--node-card-bg))); color: var(--node-type-list-operator); border-left-color: var(--node-type-list-operator); }
.node-header.type-human-input { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-human-input) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-human-input) 6%, var(--node-card-bg))); color: var(--node-type-human-input); border-left-color: var(--node-type-human-input); }
.node-header.type-answer { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-answer) 14%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-answer) 8%, var(--node-card-bg))); color: var(--node-type-answer); border-left-color: var(--node-type-answer); border-bottom-color: color-mix(in srgb, var(--node-type-answer) 25%, transparent); }
.custom-node .node-header.type-answer .node-title { color: var(--node-type-answer); }
.node-header.type-generic { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-generic) 10%, var(--node-card-bg)), color-mix(in srgb, var(--node-type-generic) 6%, var(--node-card-bg))); color: var(--node-type-generic); border-left-color: var(--node-type-generic); }

.node-breakpoint-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #dc2626;
  flex-shrink: 0;
  margin-left: 6px;
}

.node-icon {
  font-size: 16px;
  padding: 4px;
  border-radius: 6px;
  background: color-mix(in srgb, var(--card-bg) 60%, transparent);
}
.icon-start { color: var(--node-type-start); }
.icon-end { color: var(--node-type-end); }
.icon-llm { color: var(--node-type-llm); }
.icon-agent { color: var(--node-type-agent); }
.icon-knowledge-retrieval { color: var(--node-type-knowledge-retrieval); }
.icon-template-transform { color: var(--node-type-template-transform); }
.icon-if-else { color: var(--node-type-if-else); }
.icon-code { color: var(--node-type-code); }
.icon-http-request { color: var(--node-type-http-request); }
.icon-question-classifier { color: var(--node-type-question-classifier); }
.icon-tool { color: var(--node-type-tool); }
.icon-variable-aggregator { color: var(--node-type-variable-aggregator); }
.icon-variable-assigner { color: var(--node-type-variable-assigner); }
.icon-assigner { color: var(--node-type-assigner); }
.icon-loop { color: var(--node-type-loop); }
.icon-loop-start { color: var(--node-type-loop-start); }
.icon-loop-end { color: var(--node-type-loop-end); }
.icon-iteration { color: var(--node-type-iteration); }
.icon-iteration-start { color: var(--node-type-iteration-start); }
.icon-parameter-extractor { color: var(--node-type-parameter-extractor); }
.icon-document-extractor { color: var(--node-type-document-extractor); }
.icon-list-operator { color: var(--node-type-list-operator); }
.icon-human-input { color: var(--node-type-human-input); }
.icon-answer { color: var(--node-type-answer); }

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

@media (prefers-reduced-motion: reduce) {
  .custom-node,
  .node-header,
  .node-icon,
  .execution-spinner,
  .node-status-pill {
    animation: none !important;
    transition: none !important;
  }
}

.node-title {
  font-weight: 600;
  font-size: 13px;
  color: var(--text-color);
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.node-body {
  padding: 14px 16px;
  background: var(--node-card-bg);
  border-radius: 0 0 var(--node-card-radius) var(--node-card-radius);
}

.node-type {
  font-size: 10px;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 6px;
  font-weight: 600;
}

.node-model-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  margin-bottom: 6px;
  background: color-mix(in srgb, var(--node-type-llm) 18%, transparent);
  color: var(--node-type-llm);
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

/* 教学系统：执行状态用底部色条表示，与左侧节点类型色条不重叠 */
.custom-node.has-execution {
  border-bottom-width: 3px;
}
.custom-node.has-execution.execution-running {
  border-bottom-color: #3b82f6;
  box-shadow: 0 0 0 1px rgba(59, 130, 246, 0.35), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.custom-node.has-execution.execution-success {
  border-bottom-color: #22c55e;
  box-shadow: 0 0 0 1px rgba(34, 197, 94, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
.custom-node.has-execution.execution-failed {
  border-bottom-color: #ef4444;
  box-shadow: 0 0 0 1px rgba(239, 68, 68, 0.25), 0 4px 6px -1px rgba(0, 0, 0, 0.1);
}
/* 有执行但尚未有明确状态时沿用成功色 */
.custom-node.has-execution:not(.execution-running):not(.execution-failed) {
  border-bottom-color: #22c55e;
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
  background: color-mix(in srgb, var(--el-color-primary) 12%, transparent);
  color: var(--el-color-primary);
}

.exec-tag--ok {
  background: color-mix(in srgb, #22c55e 12%, transparent);
  color: #22c55e;
}

.exec-tag--fail {
  background: color-mix(in srgb, #ef4444 12%, transparent);
  color: #ef4444;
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
  color: #22c55e;
}
.exec-tag-icon--fail {
  color: #ef4444;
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
  min-height: 140px;
}
.custom-node.has-multi-handles .node-body {
  padding-right: 8px;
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
  background: color-mix(in srgb, #ef4444 12%, transparent);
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
