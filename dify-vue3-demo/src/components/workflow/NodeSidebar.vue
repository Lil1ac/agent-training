<template>
  <div class="node-sidebar-root">
    <el-popover
      :visible="popoverVisible"
      placement="bottom-start"
      :width="296"
      trigger="click"
      popper-class="node-sidebar-popover"
      @update:visible="popoverVisible = $event"
    >
      <template #reference>
        <el-button
          class="node-sidebar-trigger"
          :class="{ 'is-active': popoverVisible }"
        >
          <el-icon><List /></el-icon>
          <span>节点库</span>
        </el-button>
      </template>
      <div class="node-sidebar-panel">
        <header class="panel-header">
          <span class="panel-title">拖拽到画布添加</span>
        </header>
        <div class="node-list">
          <div
            v-for="node in availableNodes"
            :key="node.type"
            class="node-item"
            :class="{ 'is-disabled': !isAllowed(node.type) }"
            :draggable="isAllowed(node.type)"
            @dragstart="onDragStart($event, node)"
          >
            <span class="node-icon" :class="node.type" aria-hidden="true">
              <el-icon><component :is="node.icon" /></el-icon>
            </span>
            <div class="node-info">
              <span class="node-name">{{ node.label }}</span>
              <span class="node-type">{{ node.type }}</span>
            </div>
            <el-icon v-if="!isAllowed(node.type)" class="lock-icon" aria-hidden="true"><Lock /></el-icon>
          </div>
        </div>
      </div>
    </el-popover>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import {
  User, VideoPlay, ChatDotRound,
  Document, Connection, Odometer,
  Lock, Setting, List
} from '@element-plus/icons-vue'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'

const props = withDefaults(defineProps<{
  stepAllowedNodeTypes?: string[]
}>(), {
  stepAllowedNodeTypes: undefined
})

const popoverVisible = ref(false)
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
  {
    type: 'knowledge-retrieval',
    label: '知识检索',
    icon: Document,
    defaultData: {
      title: '知识检索',
      type: 'knowledge-retrieval',
      query_variable_selector: [],
      query_attachment_selector: [],
      dataset_ids: [],
      retrieval_mode: 'multiple',
      multiple_retrieval_config: {
        top_k: 4,
        reranking_mode: 'reranking_model',
        reranking_model: {
          provider: 'langgenius/tongyi/tongyi',
          model: 'gte-rerank'
        },
        reranking_enable: true
      }
    }
  },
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

const availableNodes = NODE_TYPES

const isAllowed = (type: string) => {
  if (!canAddNode(type)) return false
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
  popoverVisible.value = false
}
</script>

<style scoped>
.node-sidebar-root {
  display: inline-flex;
}

.node-sidebar-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  padding: 8px 14px;
  border-radius: 8px;
  border: 1px solid var(--card-border);
  background: var(--card-bg);
  color: var(--text-color);
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
  transition: border-color 0.2s, box-shadow 0.2s, background 0.2s;
}

.node-sidebar-trigger:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--card-bg);
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.06);
}

.node-sidebar-trigger.is-active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  box-shadow: 0 0 0 1px var(--el-color-primary);
}

.node-sidebar-panel {
  display: flex;
  flex-direction: column;
  max-height: min(70vh, 420px);
  font-family: var(--font-body);
}

.panel-header {
  flex-shrink: 0;
  padding: 10px 14px;
  border-bottom: 1px solid var(--card-border);
}

.panel-title {
  font-size: 12px;
  color: var(--text-color-secondary);
  font-weight: 500;
}

.node-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px 10px;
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
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 16px;
  flex-shrink: 0;
}

.node-icon.start { background: #2563eb; }
.node-icon.end { background: #dc2626; }
.node-icon.llm { background: #7c3aed; }
.node-icon.knowledge-retrieval { background: #059669; }
.node-icon.if-else { background: #d97706; }
.node-icon.code { background: #4f46e5; }
.node-icon.http-request { background: #475569; }
.node-icon.agent { background: #0d9488; }

.node-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0;
}

.node-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color);
  line-height: 1.3;
}

.node-type {
  font-size: 11px;
  color: var(--text-color-secondary);
  margin-top: 1px;
  text-transform: lowercase;
}

.lock-icon {
  color: var(--text-color-secondary);
  flex-shrink: 0;
  font-size: 14px;
}
</style>

<style>
.node-sidebar-popover.el-popper {
  padding: 0;
  border-radius: 12px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.1), 0 0 0 1px rgba(0, 0, 0, 0.04);
  border: 1px solid var(--card-border);
  overflow: hidden;
}
</style>
