import { processGraphData } from '@/utils/workflowSerializer'

export interface TaskGraphNodeOption {
  id: string
  type: string
  title: string
  data: Record<string, any>
}

export function parseTaskGraphData(data: any): any {
  if (typeof data !== 'string') return data || {}
  const text = data.trim()
  return text ? JSON.parse(text) : {}
}

export function getGraphPayload(data: any): { nodes?: any[]; edges?: any[] } | null {
  let raw: any = processGraphData(parseTaskGraphData(data))
  while (raw && (raw.workflow?.graph || raw.graph) && !Array.isArray(raw?.nodes)) {
    raw = raw.workflow?.graph ?? raw.graph
  }
  return raw && (Array.isArray(raw.nodes) || Array.isArray(raw.edges)) ? raw : null
}

export function mergeGraphData(baseData: any, graphDiff: any) {
  const finalData: any = { ...parseTaskGraphData(baseData) }
  if (finalData.workflow?.graph) {
    finalData.workflow.graph = {
      ...finalData.workflow.graph,
      ...graphDiff
    }
    return finalData
  }

  finalData.graph = {
    ...(finalData.graph || {}),
    ...graphDiff
  }
  if (!finalData.features) {
    finalData.features = {
      opening_statement: '',
      suggested_questions: [],
      suggested_questions_after_answer: { enabled: false },
      speech_to_text: { enabled: false },
      text_to_speech: { enabled: false },
      retriever_resource: { enabled: true },
      sensitive_word_avoidance: { enabled: false },
      file_upload: { enabled: false }
    }
  }
  if (!Array.isArray(finalData.environment_variables)) finalData.environment_variables = []
  if (!Array.isArray(finalData.conversation_variables)) finalData.conversation_variables = []
  return finalData
}

export function toGraphNodeOptions(graphPayload: { nodes?: any[] } | null | undefined): TaskGraphNodeOption[] {
  const nodes: any[] = Array.isArray(graphPayload?.nodes) ? graphPayload.nodes : []
  return nodes.map((n: any) => {
    const data = n?.data || {}
    const type = data.type || data.originalType || n.originalType || n.type || ''
    const title = data.title || data.label || ''
    return { id: String(n.id), type: String(type), title: String(title), data }
  })
}
