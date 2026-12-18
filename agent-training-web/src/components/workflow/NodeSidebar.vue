<template>
  <div class="node-sidebar-root" :class="{ 'is-embedded': hideHeader }">
    <header v-if="!hideHeader" class="sidebar-header">
      <span class="sidebar-title">节点库</span>
      <button v-if="learn" type="button" class="guide-trigger" @click="showGuide = true">节点图鉴</button>
      <span class="sidebar-hint">{{ learn ? '点击添加，或拖到画布中' : '拖到画布中添加' }}</span>
    </header>
    <div v-if="learn" class="learn-search">
      <el-input v-model="keyword" :prefix-icon="Search" clearable placeholder="搜索节点或用途" aria-label="搜索节点或用途" />
      <button v-if="hideHeader" type="button" class="guide-trigger" @click="showGuide = true">节点图鉴</button>
    </div>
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
            :role="learn?'button':undefined" :tabindex="learn&&isAllowed(node.type)?0:undefined"
            :aria-disabled="!isAllowed(node.type)"
            @keydown.enter.prevent="chooseNode(node.type)" @keydown.space.prevent="chooseNode(node.type)"
            @click="chooseNode(node.type)"
            @dragstart="onDragStart($event, node)"
          >
            <span class="node-icon" :style="{ '--node-ink': getNodeColor(node.type) }" aria-hidden="true">
              <el-icon><component :is="node.icon" /></el-icon>
            </span>
            <span class="node-name">{{ learn ? nodeGuide[node.type]?.[0] || node.label : node.label }}
              <small v-if="learn">{{ practiceNodeWarning(node.type, practice) || nodeGuide[node.type]?.[1] }}</small>
            </span>
            <el-icon v-if="!isAllowed(node.type)" class="lock-icon" aria-hidden="true"><Lock /></el-icon>
          </div>
        </div>
      </section>
      <p v-if="learn && !groupedNodes.length" class="learn-empty" role="status">没有匹配的节点</p>
    </div>
    <el-dialog v-if="learn" v-model="showGuide" title="节点图鉴" append-to-body width="min(820px, 94vw)">
      <div class="learn-cards">
        <article v-if="grading&&practice?.student&&route.params.taskId">
          <b>文件输入与文字识别</b><small>OCR</small>
          <p>试着从一张通知照片里提取正文，再检查数字和换行。</p>
          <router-link class="guide-add guide-try" target="_blank" rel="noopener" :to="{name:'learning-problem-lab',params:{taskId:route.params.taskId},query:{node:'file'}}">独立实验 ↗</router-link>
        </article>
        <article v-for="(info,type) in nodeGuide" :key="type">
          <b>{{ info[0] }}</b><small>{{ type }}</small>
          <p>{{ info[2] }}</p>
          <router-link v-if="grading&&practice?.student&&route.params.taskId" class="guide-add guide-try" target="_blank" rel="noopener"
            :to="{name:'learning-problem-lab',params:{taskId:route.params.taskId},query:{node:String(type)}}">独立实验 ↗</router-link>
          <button type="button" class="guide-add" v-if="typeToNode.has(String(type))" :disabled="!isAllowed(String(type))"
            @click="chooseNode(String(type))">{{practiceNodeWarning(String(type), practice)||'加入画布'}}</button>
        </article>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { nodeGuide } from './nodeGuide'
import {useRoute} from 'vue-router'
const route=useRoute()

import { practiceNodeWarning, usePracticeContext } from './composables/usePracticeContext'
import { loadModelCatalog } from '@/composables/useModelCatalog'
import { useTaskStore } from '@/stores/taskStore'
import { getActiveWorkflowNodes } from '@/utils/workflowGraph'
import { nodeLabel } from '@/utils/workflowGraphSpec'
import { Lock, Search } from '@element-plus/icons-vue'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { getNodeColor, NODE_DEFINITIONS } from './nodes'

const keyword = ref('')
const showGuide = ref(false)
const practice = usePracticeContext()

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
  selectedNode?: any
  /** 嵌入抽屉/弹层时隐藏顶部标题，由外层提供 */
  hideHeader?: boolean
  learn?: boolean
  grading?: boolean
}>(), {
  stepAllowedNodeTypes: undefined,
  selectedNode: undefined,
  hideHeader: false
})

const { canAddNode, supportsNode } = useWorkflowPermission()

onMounted(() => {
  void loadModelCatalog('llm')
  void loadModelCatalog('rerank')
})

const taskStore = useTaskStore()
const inLoopContext = computed(() => {
  const n = props.selectedNode
  if (!n) return false
  const t = n.data?.type || n.data?.originalType || ''
  if (t === 'loop') return true
  const owner = n.parentNode ?? n.parentId
  if (!owner) return false
  const nodes = getActiveWorkflowNodes(taskStore.originalGraph?.nodes, taskStore.addedNodes, taskStore.deletedNodes)
  return nodes.some(parent => parent.id === owner && parent.data?.type === 'loop')
})

const typeToNode = computed(() => {
  const map = new Map<string, any>()
  NODE_DEFINITIONS.forEach((definition) => {
    if (!definition.sidebar.internal) {
      map.set(definition.type, {
        type: definition.type,
        label: nodeLabel(definition.type, definition.label),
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
      if (!supportsNode(type)) return
      if (props.learn && ![type,...(nodeGuide[type]||[])].join(' ').toLowerCase().includes(keyword.value.trim().toLowerCase())) return
      if (type === 'loop-end' && !inLoopContext.value) return
      const node = typeToNodeMap.get(type)
      if (node) nodes.push(node)
    })
    if (nodes.length > 0) {
      const label = cat.category === 'answer' ? '回答' : cat.label
      list.push({ category: cat.category, label, nodes })
    }
  })
  return list
})

function isAllowed(type: string) {
  if (type === 'loop-end' && !inLoopContext.value) return false
  if (practiceNodeWarning(type, practice.value)) return false
  if (!canAddNode(type)) return false
  if (props.stepAllowedNodeTypes !== undefined) {
    return props.stepAllowedNodeTypes.includes(type)
  }
  return true
}

const emit=defineEmits<{insert:[type:string]}>()
function chooseNode(type:string) {
  if(!props.learn || !isAllowed(type))return
  showGuide.value=false
  emit('insert',type)
}
function onDragStart(event: DragEvent, node: any) {
  if (!isAllowed(node.type)) return event.preventDefault()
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
.learn-search { display: grid; gap: 6px; padding: 8px 12px 4px; }
.guide-trigger {
  color: var(--practice-accent);
  border: 0;
  background: transparent;
  font: 500 13px/1.5 var(--font-body);
  cursor: pointer;
  border-radius: var(--el-border-radius-base);
  padding: 5px 6px;
}
.learn-cards {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr));
  max-height: 64vh;
  overflow: auto;
  overscroll-behavior: contain;
}
.learn-cards article {
  padding: 16px;
  border-radius: var(--portal-radius);
  border: 1px solid var(--student-border);
  line-height: 1.65;
}
.learn-cards article p { margin: 6px 0 0; color: var(--portal-secondary); }
.guide-add {
  display: inline-flex;
  border: none;
  background: var(--practice-soft);
  color: var(--practice-deep);
  padding: 6px 10px;
  border-radius: var(--el-border-radius-base);
  margin-top: 10px;
  font: 500 13px/1.5 var(--font-body);
  cursor: pointer;
}
.guide-try { text-decoration: none; margin-right: 8px; background: transparent; padding-inline: 0 6px; }
.guide-add:disabled { color: var(--student-muted); cursor: default; background: var(--student-hover); }
.learn-cards small { margin-left: 8px; color: var(--student-muted); }
.learn-empty { color: var(--student-muted); font-size: 13px; padding: 8px; }
.node-sidebar-root .node-item .node-name:has(small) { white-space: normal; line-height: 1.5; font-weight: 600; }
.node-name small { display: block; color: var(--student-muted); font-size: 12px; font-weight: 400; }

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
  display: grid;
  grid-template-columns: 1fr auto;
  align-items: center;
  flex-shrink: 0;
  padding: 6px 8px 0 14px;
}

.sidebar-title {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-color);
}

.sidebar-hint {
  grid-column: 1 / -1;
  font-size: 12px;
  color: var(--text-color-secondary);
  margin-top: 2px;
}

.sidebar-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 8px;
}

.node-sidebar-root.is-embedded { border-right: 0; }
.node-sidebar-root.is-embedded .sidebar-list {
  padding: 4px 3px;
}

.node-group {
  margin-bottom: 8px;
}

.node-group:last-child {
  margin-bottom: 0;
}

.node-sidebar-root .group-title {
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);
  padding: 4px 6px;
  margin-bottom: 2px;
}

.group-items {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.node-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px;
  border-radius: var(--el-border-radius-base);
  border: 1px solid transparent;
  background: var(--student-surface);
  cursor: grab;
}

@media (hover: hover) {
  .node-item:hover:not(.is-disabled), .guide-trigger:hover, .guide-try:hover { background: var(--student-accent-soft); }
  .guide-add:hover:not(.guide-try, :disabled) { background: var(--student-accent); color: var(--workbench-on-accent); }
}

.node-item:active:not(.is-disabled) {
  cursor: grabbing;
}

.node-item.is-disabled {
  cursor: not-allowed;
  background: var(--bg-color);
}

.node-icon {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: color-mix(in srgb, var(--node-ink) 70%, var(--student-text));
  background: color-mix(in srgb, var(--node-ink) 13%, var(--student-surface));
  font-size: 16px;
  flex-shrink: 0;
}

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
