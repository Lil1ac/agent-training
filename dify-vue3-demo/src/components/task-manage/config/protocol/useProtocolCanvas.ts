/**
 * 画布数据与选中状态：答案图、实时进度图、点选模式与选中节点。
 * 对应界面：左侧「答案图 / 实时进度」两个 Tab 的数据与点击展示属性。
 */
import { computed, ref } from 'vue'
import type { Ref } from 'vue'
import type { StandardStepProtocol } from '@/api/types'
import { generatePreview } from '@/utils/previewGraph'

function extractGraphForCanvas(obj: any): { nodes: any[]; edges: any[] } {
  if (!obj || typeof obj !== 'object') return { nodes: [], edges: [] }
  const g = obj.workflow?.graph ?? obj.graph ?? obj
  const nodes = Array.isArray(g?.nodes) ? g.nodes : []
  const edges = Array.isArray(g?.edges) ? g.edges : []
  return { nodes, edges }
}

export function useProtocolCanvas(
  localProtocol: Ref<StandardStepProtocol>,
  activeIndex: Ref<number>,
  answerGraph: () => any,
  templateGraph: () => any
) {
  const answerGraphForCanvas = computed(() => extractGraphForCanvas(answerGraph()))

  const previewState = computed(() =>
    generatePreview(
      localProtocol.value.steps,
      templateGraph(),
      answerGraph(),
      activeIndex.value
    )
  )

  const answerSelectedNode = ref<{ id: string; data?: any; [k: string]: any } | null>(null)
  const previewSelectedNode = ref<{ id: string; data?: any; [k: string]: any } | null>(null)

  function onPreviewNodeClick(node: { id: string; data?: any; [k: string]: any }) {
    if (node?.id) previewSelectedNode.value = node
  }

  return {
    answerGraphForCanvas,
    previewState,
    answerSelectedNode,
    previewSelectedNode,
    onPreviewNodeClick,
    extractGraphForCanvas
  }
}
