<template>
  <div class="node-sidebar glass-panel-sm">
    <div class="sidebar-header">
      <h4>节点库</h4>
      <span class="text-xs text-gray-400">拖拽节点到画布</span>
    </div>
    
    <div class="node-list">
      <div 
        v-for="node in availableNodes" 
        :key="node.type"
        class="node-item"
        :class="{ 'is-disabled': !isAllowed(node.type) }"
        :draggable="isAllowed(node.type)"
        @dragstart="onDragStart($event, node)"
      >
        <div class="node-icon-wrapper" :class="node.type">
          <el-icon><component :is="node.icon" /></el-icon>
        </div>
        <div class="node-info">
          <span class="node-name">{{ node.label }}</span>
          <span class="node-type-text">{{ node.type }}</span>
        </div>
        <el-icon v-if="!isAllowed(node.type)" class="lock-icon"><Lock /></el-icon>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { 
  User, VideoPlay, ChatDotRound, 
  Document, Connection,  Odometer,
  Lock, Setting
} from '@element-plus/icons-vue'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'

const props = withDefaults(defineProps<{
  stepAllowedNodeTypes?: string[]
}>(), {
  stepAllowedNodeTypes: undefined
})

const { canAddNode } = useWorkflowPermission()

const NODE_TYPES = [
  { 
    type: 'start', 
    label: '开始', 
    icon: User, 
    defaultData: { 
      type: 'start',
      title: '用户输入', 
      variables: [
        {
          variable: 'text',
          label: 'text', 
          type: 'text-input',
          max_length: 48,
          required: true,
          options: [],
          placeholder: '',
          default: '',
          hint: ''
        }
      ] 
    } 
  },
  { 
    type: 'end', 
    label: '结束', 
    icon: VideoPlay, 
    defaultData: { 
      type: 'end',
      title: '输出',
      outputs: [] 
    } 
  },
  { 
    type: 'llm', 
    label: '大模型', 
    icon: ChatDotRound, 
    defaultData: { 
      type: 'llm',
      title: 'LLM', 
      model: { 
        provider: 'langgenius/tongyi/tongyi', 
        name: 'qwen3-8b', 
        mode: 'chat', 
        completion_params: { temperature: 0.7 } 
      },
      prompt_template: [
        { role: 'system', text: '', id: crypto.randomUUID() }
      ],
      context: { enabled: false, variable_selector: [] },
      vision: { enabled: false }
    } 
  },
  { type: 'knowledge-retrieval', label: '知识检索', icon: Document, defaultData: { title: '知识检索', type: 'knowledge-retrieval' } },
  { type: 'if-else', label: '逻辑判断', icon: Connection, defaultData: { title: '逻辑判断', type: 'if-else' } },
  { type: 'code', label: '代码执行', icon: Odometer, defaultData: { title: '代码执行', type: 'code' } },
  { type: 'http-request', label: 'HTTP 请求', icon: Setting, defaultData: { title: 'HTTP 请求', type: 'http-request' } },
  {
    type: 'agent',
    label: 'Agent',
    icon: ChatDotRound,
    defaultData: {
      type: 'agent',
      title: 'Agent',
      agent_strategy_provider_name: 'langgenius/agent/agent',
      agent_strategy_name: 'function_calling',
      agent_strategy_label: 'FunctionCalling',
      tool_node_version: '2',
      output_schema: {},
      agent_parameters: {
        instruction: { type: 'constant', value: '' },
        query: { type: 'constant', value: '' },
        model: {
          type: 'constant',
          value: {
            provider: 'langgenius/tongyi/tongyi',
            model: 'qwen3-8b',
            model_type: 'llm',
            mode: 'chat',
            completion_params: {},
            type: 'model-selector'
          }
        },
        tools: { type: 'constant', value: [] },
        max_iterations: { type: 'constant', value: 3 }
      }
    }
  }
]

const availableNodes = computed(() => NODE_TYPES)

const isAllowed = (type: string) => {
  if (!canAddNode(type)) return false
  // stepAllowedNodeTypes 只要被传入，就表示启用“步骤级节点新增限制”
  // - undefined：不限制（走全局 canAddNode）
  // - []：本步骤禁止新增任何节点
  // - ['llm']：仅允许新增指定类型
  if (props.stepAllowedNodeTypes !== undefined) {
    return props.stepAllowedNodeTypes.includes(type)
  }
  return true
}

const onDragStart = (event: DragEvent, node: any) => {
  if (event.dataTransfer) {
    event.dataTransfer.setData('application/vueflow', JSON.stringify(node))
    event.dataTransfer.effectAllowed = 'move'
  }
}
</script>

<style scoped>
.node-sidebar {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--card-bg);
  border-right: 1px solid var(--card-border);
}

.sidebar-header {
  padding: 14px 16px;
  border-bottom: 1px solid var(--card-border);
  background: linear-gradient(180deg, #fafbfc 0%, var(--card-bg) 100%);
}

.sidebar-header h4 {
  margin: 0 0 2px 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-color);
  letter-spacing: 0.03em;
}

.sidebar-header .text-xs {
  font-size: 11px;
  color: var(--text-color-secondary);
  letter-spacing: 0.01em;
}

.node-list {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.node-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--el-border-radius-base);
  border: 1px solid transparent;
  background: var(--card-bg);
  cursor: grab;
  transition: border-color 0.2s ease, transform 0.2s ease, box-shadow 0.2s ease;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
}

.node-item:hover:not(.is-disabled) {
  border-color: #3b82f6;
  transform: translateY(-1px);
  box-shadow: 0 4px 6px -1px rgba(59, 130, 246, 0.15);
}

.node-item.is-disabled {
  opacity: 0.55;
  cursor: not-allowed;
  background: var(--bg-color);
}

.node-icon-wrapper {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-size: 16px;
  flex-shrink: 0;
}

/* Node Type Colors — 与画布内节点一致 */
.node-icon-wrapper.start { background: linear-gradient(135deg, #3b82f6, #2563eb); }
.node-icon-wrapper.end { background: linear-gradient(135deg, #ef4444, #dc2626); }
.node-icon-wrapper.llm { background: linear-gradient(135deg, #8b5cf6, #7c3aed); }
.node-icon-wrapper.knowledge-retrieval { background: linear-gradient(135deg, #10b981, #059669); }
.node-icon-wrapper.if-else { background: linear-gradient(135deg, #f59e0b, #d97706); }
.node-icon-wrapper.code { background: linear-gradient(135deg, #6366f1, #4f46e5); }
.node-icon-wrapper.http-request { background: linear-gradient(135deg, #64748b, #475569); }
.node-icon-wrapper.agent { background: linear-gradient(135deg, #06b6d4, #0891b2); }

.node-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.node-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color);
}

.node-type-text {
  font-size: 11px;
  color: var(--text-color-secondary);
  margin-top: 1px;
}

.lock-icon {
  color: var(--text-color-secondary);
  flex-shrink: 0;
}
</style>
