/**
 * 画布数据与选中状态：答案图、实时进度图、点选模式与选中节点。
 * 对应界面：左侧「答案图 / 实时进度」两个 Tab 的数据与点击展示属性。
 */
import { computed, ref } from 'vue'
import type { Ref } from 'vue'
import type { StandardStepProtocol } from '@/api/types'
import { extractGraphForCanvas, generatePreview } from '../../../../utils/previewGraph.ts'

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
  // 只记选中的 ID。步骤切换后重新从该步的预览图取节点，避免面板继续显示上一步的答案。
  const selectedId = ref<string | null>(null)
  const previewSelectedNode = computed(() =>
    previewState.value.nodes.find(node => node.id === selectedId.value) ?? null
  )

  function onPreviewNodeClick(node: { id: string } | null) {
    selectedId.value = node?.id ?? null
  }

  return {
    answerGraphForCanvas,
    previewState,
    answerSelectedNode,
    previewSelectedNode,
    onPreviewNodeClick
  }
}
