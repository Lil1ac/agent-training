/**
 * 工作流变量选择器组合逻辑：从当前画布节点、输出变量和聊天系统变量生成变量分组。
 * 供节点配置面板选择变量使用，不负责修改节点数据。
 */
import { computed, ref, type Ref } from 'vue'
import { getOutputVariables } from '../nodes'
import { CHAT_SYSTEM_VARIABLES, isChatWorkflow } from '@/utils/workflowChatUtils'

export interface VariableOption {
  label: string
  value: string
  type: string
}

export interface VariableGroup {
  id: string
  label: string
  options: VariableOption[]
}

const PROMPT_SYSTEM_VARS: VariableOption[] = [
  { label: 'sys.user_id', value: 'user_id', type: 'String' },
  { label: 'sys.app_id', value: 'app_id', type: 'String' },
  { label: 'sys.workflow_id', value: 'workflow_id', type: 'String' },
  { label: 'sys.timestamp', value: 'timestamp', type: 'Number' }
]

/** 聊天工作流下插入变量用的系统变量（sys.query、sys.files），value 为引用时的 varKey */
const CHAT_INSERT_SYS_VARS: VariableOption[] = CHAT_SYSTEM_VARIABLES.map(sv => ({
  label: sv.id,
  value: sv.id.replace('sys.', ''),
  type: sv.type
}))

function normalizedType(t: string) {
  return (t || '').toLowerCase().replace(/_/g, '-')
}

/**
 * 基于 sourceNodes 生成插入变量用的分组（按节点 + 系统变量），供 LLM/Agent 插入变量使用；由注册表统一提供节点输出变量。
 * difyAppMode 用于 Start 节点：仅 advanced-chat 时在变量选择中展示 query、files。
 * editingNodeRef：当前编辑的节点，用于迭代内时让迭代节点暴露「当前迭代」item/index。
 */
export function usePromptVariableGroups(
  sourceNodes: Ref<any[]>,
  difyAppModeRef?: Ref<string | undefined>,
  editingNodeRef?: Ref<any>,
  environmentVariablesRef?: Ref<Array<{ name: string; value_type?: string }> | undefined>,
  conversationVariablesRef?: Ref<Array<{ name: string; value_type?: string }> | undefined>
) {
  const promptVariableGroups = computed<VariableGroup[]>(() => {
    const groups: VariableGroup[] = []
    const difyAppMode = difyAppModeRef?.value
    const editingNode = editingNodeRef?.value
    sourceNodes.value.forEach((node: any) => {
      const nodeType = node.data?.type || node.data?.originalType
      const typeNorm = normalizedType(nodeType)
      let options: VariableOption[] = []
      const outOpts = {
        difyAppMode,
        iterationContextNodeId: editingNode?.data?.iteration_id,
        currentSourceNodeId: node.id
      }
      if (node.data?.outputs && Array.isArray(node.data.outputs) && node.data.outputs.length > 0) {
        options = node.data.outputs.map((v: any) => ({
          label: v.variable || v.name || 'unknown',
          value: v.variable || v.name || 'unknown',
          type: (v.type as string) || 'String'
        }))
      } else {
        const outVars = getOutputVariables(typeNorm, node.data || {}, outOpts)
        options = outVars.map(v => ({ label: v.name, value: v.name, type: v.type }))
      }
      if (options.length > 0) {
        const isIterationContext = typeNorm === 'iteration' && options.some((o: VariableOption) => o.value === 'item')
        groups.push({
          id: node.id,
          label: isIterationContext ? '当前迭代' : (node.data?.title || node.data?.label || node.id || '节点'),
          options
        })
      }
    })
    const isChat = isChatWorkflow(difyAppMode)
    const envVars = environmentVariablesRef?.value ?? []
    if (envVars.length > 0) {
      groups.push({
        id: 'env',
        label: '环境变量',
        options: envVars
          .filter(v => (v.name || '').trim())
          .map(v => ({ label: `env.${v.name}`, value: v.name, type: v.value_type || 'String' }))
      })
    }
    const conversationVars = conversationVariablesRef?.value ?? []
    if (isChat && conversationVars.length > 0) {
      groups.push({
        id: 'conversation',
        label: '会话变量',
        options: conversationVars
          .filter(v => (v.name || '').trim())
          .map(v => ({ label: `conversation.${v.name}`, value: v.name, type: v.value_type || 'String' }))
      })
    }
    const sysOptions = isChat
      ? [...CHAT_INSERT_SYS_VARS, ...PROMPT_SYSTEM_VARS]
      : PROMPT_SYSTEM_VARS
    groups.push({
      id: 'sys',
      label: '系统变量',
      options: sysOptions
    })
    return groups
  })

  const searchText = ref('')
  const filteredPromptVariableGroups = computed(() => {
    if (!searchText.value) return promptVariableGroups.value
    const lower = searchText.value.toLowerCase()
    return promptVariableGroups.value
      .map(g => ({
        ...g,
        options: g.options.filter(o => o.label.toLowerCase().includes(lower))
      }))
      .filter(g => g.options.length > 0)
  })

  return {
    promptVariableGroups,
    searchText,
    filteredPromptVariableGroups
  }
}
