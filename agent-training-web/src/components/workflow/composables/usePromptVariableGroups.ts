import { computed, type Ref } from 'vue'
import { nativeSourceVariables } from '@/utils/workflowGraphSpec'
import { isChatWorkflow } from '@/utils/workflowChatUtils'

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

/** 提示词和普通变量选择器共享可见范围，容器内只能读取当前轮次的输入。 */
export function usePromptVariableGroups(
  sourceNodes: Readonly<Ref<any[]>>,
  workflowMode?: Readonly<Ref<string | undefined>>,
  editingNode?: Readonly<Ref<any>> | null
) {
  const promptVariableGroups = computed<VariableGroup[]>(() => {
    const groups: VariableGroup[] = []
    for (const node of sourceNodes.value) {
      const options = nativeSourceVariables(node, editingNode?.value, isChatWorkflow(workflowMode?.value))
      if (!options.length) continue
      const currentIteration = node.data?.type === 'iteration' && options.some(item => item.value === 'item')
      groups.push({
        id: node.id,
        label: currentIteration ? '当前迭代' : (node.data?.title || node.data?.label || node.id),
        options
      })
    }
    return groups
  })
  return { promptVariableGroups }
}
