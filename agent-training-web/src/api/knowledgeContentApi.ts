import request from '@/utils/request'

export interface KnowledgeSegment {
  id: string
  position: number
  content: string
  answer?: string | null
  enabled: boolean
  children: Array<{ id: string; content: string }>
}
export interface KnowledgeContent {
  originalText: string
  text: string
  docForm: string
  revision: number
  parseStage: 'EXTRACTED' | 'SEGMENTED'
  syncStatus: string
  segments: { items: KnowledgeSegment[]; total: number; page: number; pageSize: number }
}
export interface KnowledgeContentEdit {
  revision: number
  content?: string
  answer?: string
  enabled?: boolean
  children?: string[]
}
const path = (dataset: string, document: string) => `/knowledge/student/datasets/${dataset}/documents/${document}/content`
export const knowledgeContentApi = {
  get: (dataset: string, document: string, page = 1) =>
    request.get<unknown, KnowledgeContent>(path(dataset, document), { params: { page, size: 20 } }),
  edit: (dataset: string, document: string, segment: string, value: KnowledgeContentEdit) =>
    request.put<unknown, void>(`${path(dataset, document)}/segments/${segment}`, value)
}
