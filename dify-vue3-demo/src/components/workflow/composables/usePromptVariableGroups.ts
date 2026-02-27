import { computed, ref, type Ref } from 'vue'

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

/**
 * 基于 sourceNodes 生成插入变量用的分组（按节点 + 系统变量），供 LLM/Agent 插入变量使用。
 */
export function usePromptVariableGroups(sourceNodes: Ref<any[]>) {
  const promptVariableGroups = computed<VariableGroup[]>(() => {
    const groups: VariableGroup[] = []
    sourceNodes.value.forEach((node: any) => {
      const nodeType = node.data?.type || node.data?.originalType
      let options: VariableOption[] = []
      if (node.data?.outputs && Array.isArray(node.data.outputs) && node.data.outputs.length > 0) {
        options = node.data.outputs.map((v: any) => ({
          label: v.variable || v.name || 'unknown',
          value: v.variable || v.name || 'unknown',
          type: (v.type as string) || 'String'
        }))
      } else if (nodeType === 'start') {
        options = (node.data?.variables || []).map((v: any) => ({
          label: v.label || v.variable,
          value: v.variable,
          type: (v.type as string) || 'String'
        }))
      } else if (nodeType === 'llm') {
        options = [
          { label: 'text', value: 'text', type: 'String' },
          { label: 'usage', value: 'usage', type: 'Object' }
        ]
      } else if (nodeType === 'agent') {
        options = [
          { label: 'text', value: 'text', type: 'String' },
          { label: 'usage', value: 'usage', type: 'Object' }
        ]
      } else if (nodeType === 'knowledge-retrieval') {
        options = [{ label: 'result', value: 'result', type: 'Array[Object]' }]
      } else if (nodeType === 'template-transform') {
        options = [{ label: 'output', value: 'output', type: 'String' }]
      } else if (nodeType === 'code') {
        options = [{ label: 'result', value: 'result', type: 'Any' }]
      } else if (nodeType === 'http-request') {
        options = [
          { label: 'body', value: 'body', type: 'String' },
          { label: 'status_code', value: 'status_code', type: 'Number' },
          { label: 'headers', value: 'headers', type: 'Object' },
          { label: 'files', value: 'files', type: 'Array[File]' }
        ]
      }
      if (options.length > 0) {
        groups.push({
          id: node.id,
          label: node.data?.title || node.data?.label || node.id || '节点',
          options
        })
      }
    })
    groups.push({
      id: 'sys',
      label: 'SYSTEM',
      options: PROMPT_SYSTEM_VARS.map(v => ({ ...v, value: v.value }))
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
