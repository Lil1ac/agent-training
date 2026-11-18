<template>
  <div class="node-sidebar-root" :class="{ 'is-embedded': hideHeader }">
    <header v-if="!hideHeader" class="sidebar-header">
      <span class="sidebar-title">节点库</span>
      <span class="sidebar-hint">拖拽到画布添加</span>
    </header>
    <div class="sidebar-list">
      <section
        v-for="group in groupedNodes"
        :key="group.category"
        class="node-group"
      >
        <div class="group-title">{{ group.label }}</div>
        <div class="group-items">
          <div
            v-for="node in group.nodes"
            :key="node.type"
            class="node-item"
            :class="{ 'is-disabled': !isAllowed(node.type) }"
            :draggable="isAllowed(node.type)"
            @dragstart="onDragStart($event, node)"
          >
            <span class="node-icon" :class="node.type" aria-hidden="true">
              <el-icon><component :is="node.icon" /></el-icon>
            </span>
            <span class="node-name">{{ node.label }}</span>
            <el-icon v-if="!isAllowed(node.type)" class="lock-icon" aria-hidden="true"><Lock /></el-icon>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { loadModelCatalog } from '@/composables/useModelCatalog'
import { Lock } from '@element-plus/icons-vue'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { NODE_DEFINITIONS } from './nodes'

/** 节点分类及顺序：分类名 -> 该分类下节点 type 顺序 */
const NODE_CATEGORIES: { category: string; label: string; types: string[] }[] = [
  { category: 'start-end', label: '开始与结束', types: ['start', 'end'] },
  { category: 'llm', label: 'LLM 与智能体', types: ['llm', 'agent'] },
  { category: 'retrieval', label: '知识检索', types: ['knowledge-retrieval'] },
  { category: 'branch', label: '逻辑与分支', types: ['if-else', 'question-classifier'] },
  { category: 'loop', label: '循环与迭代', types: ['loop', 'iteration'] },
  { category: 'data', label: '数据处理', types: ['template-transform', 'code', 'variable-aggregator', 'assigner', 'parameter-extractor', 'document-extractor', 'list-operator'] },
  { category: 'tool-request', label: '工具与请求', types: ['tool', 'http-request'] },
  { category: 'answer', label: '对话终点', types: ['answer'] },
  { category: 'loop-inner', label: '循环内节点', types: ['loop-end'] }
]

const props = withDefaults(defineProps<{
  stepAllowedNodeTypes?: string[]
  allowAnswerNode?: boolean
  selectedNode?: any
  /** 嵌入抽屉/弹层时隐藏顶部标题，由外层提供 */
  hideHeader?: boolean
}>(), {
  stepAllowedNodeTypes: undefined,
  allowAnswerNode: false,
  selectedNode: undefined,
  hideHeader: false
})

const { canAddNode } = useWorkflowPermission()

onMounted(() => {
  void loadModelCatalog('llm')
  void loadModelCatalog('rerank')
})

const inLoopContext = computed(() => {
  const n = props.selectedNode
  if (!n) return false
  const t = n.data?.type || n.data?.originalType || ''
  if (t === 'loop') return true
  return !!n.data?.loop_id
})

const typeToNode = computed(() => {
  const map = new Map<string, any>()
  NODE_DEFINITIONS.forEach((definition) => {
    if (!definition.sidebar.internal) {
      map.set(definition.type, {
        type: definition.type,
        label: definition.label,
        icon: definition.icon,
        sidebar: definition.sidebar
      })
    }
  })
  return map
})

const groupedNodes = computed(() => {
  const list: { category: string; label: string; nodes: any[] }[] = []
  const typeToNodeMap = typeToNode.value

  NODE_CATEGORIES.forEach((cat) => {
    const nodes: any[] = []
    cat.types.forEach((type) => {
      if (type === 'loop-end' && !inLoopContext.value) return
      const node = typeToNodeMap.get(type)
      if (node) nodes.push(node)
    })
    if (nodes.length > 0) {
      list.push({ category: cat.category, label: cat.label, nodes })
    }
  })
  return list
})

function isAllowed(type: string) {
  if (type === 'answer' && !props.allowAnswerNode) return false
  if (type === 'loop-end' && !inLoopContext.value) return false
  if (!canAddNode(type)) return false
  if (props.stepAllowedNodeTypes !== undefined) {
    return props.stepAllowedNodeTypes.includes(type)
  }
  return true
}

function onDragStart(event: DragEvent, node: any) {
  if (event.dataTransfer) {
    const payload = {
      type: node.type,
      label: node.label,
      icon: node.icon
    }
    event.dataTransfer.setData('application/vueflow', JSON.stringify(payload))
    event.dataTransfer.effectAllowed = 'move'
  }
}
</script>

<style scoped>
.node-sidebar-root {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: var(--card-bg);
  border-right: 1px solid var(--card-border);
  font-family: var(--font-body);
}

.sidebar-header {
  flex-shrink: 0;
  padding: 12px 14px;
  border-bottom: 1px solid var(--card-border);
  background: var(--bg-color);
}

.sidebar-title {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-color);
}

.sidebar-hint {
  display: block;
  font-size: 11px;
  color: var(--text-color-secondary);
  margin-top: 2px;
}

.sidebar-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px 10px;
}

.node-sidebar-root.is-embedded .sidebar-list {
  padding-top: 12px;
}

.node-group {
  margin-bottom: 14px;
}

.node-group:last-child {
  margin-bottom: 0;
}

.group-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  padding: 4px 8px 6px;
  margin-bottom: 2px;
}

.group-items {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.node-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: var(--bg-color);
  cursor: grab;
  transition: border-color 0.15s ease, background 0.15s ease, box-shadow 0.15s ease;
}

.node-item:hover:not(.is-disabled) {
  border-color: var(--el-color-primary-light-5);
  background: var(--card-bg);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}

.node-item:active:not(.is-disabled) {
  cursor: grabbing;
}

.node-item.is-disabled {
  opacity: 0.55;
  cursor: not-allowed;
  background: var(--bg-color);
}

.node-icon {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 16px;
  flex-shrink: 0;
}

.node-icon.start { background: var(--node-type-start); }
.node-icon.end { background: var(--node-type-end); }
.node-icon.llm { background: var(--node-type-llm); }
.node-icon.knowledge-retrieval { background: var(--node-type-knowledge-retrieval); }
.node-icon.if-else { background: var(--node-type-if-else); }
.node-icon.code { background: var(--node-type-code); }
.node-icon.http-request { background: var(--node-type-http-request); }
.node-icon.agent { background: var(--node-type-agent); }
.node-icon.template-transform { background: var(--node-type-template-transform); }
.node-icon.question-classifier { background: var(--node-type-question-classifier); }
.node-icon.tool { background: var(--node-type-tool); }
.node-icon.variable-aggregator { background: var(--node-type-variable-aggregator); }
.node-icon.assigner { background: var(--node-type-assigner); }
.node-icon.parameter-extractor { background: var(--node-type-parameter-extractor); }
.node-icon.document-extractor { background: var(--node-type-document-extractor); }
.node-icon.list-operator { background: var(--node-type-list-operator); }
.node-icon.loop { background: var(--node-type-loop); }
.node-icon.iteration { background: var(--node-type-iteration); }
.node-icon.loop-end { background: var(--node-type-loop-end); }
.node-icon.answer { background: var(--node-type-answer); }

.node-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color);
  line-height: 1.3;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lock-icon {
  color: var(--text-color-secondary);
  flex-shrink: 0;
  font-size: 14px;
}
</style>
