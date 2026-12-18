import request from '@/utils/request'

export interface KnowledgeSegment {
  id: string
  position: number
  sourcePage?: number
  extractionMethod?: string
  content: string
  enabled: boolean
}
export function segmentSource(segment: KnowledgeSegment): string {
  if (!segment.sourcePage || !segment.extractionMethod) return ''
  if (segment.extractionMethod === 'docx') return 'Word 正文'
  return '第 ' + segment.sourcePage + ' 页 · ' + (segment.extractionMethod === 'ocr' ? 'OCR' : '文字层')
}

export interface KnowledgeContent {
  originalText: string
  text: string
  revision: number
  syncStatus: string
  segments: { items: KnowledgeSegment[]; total: number; page: number; pageSize: number }
}
export interface KnowledgeContentEdit {
  revision: number
  content?: string
  enabled?: boolean
}
const path = (dataset: string, document: string) => `/knowledge/student/datasets/${dataset}/documents/${document}/content`
export const knowledgeContentApi = {
  get: (dataset: string, document: string, page = 1) =>
    request.get<unknown, KnowledgeContent>(path(dataset, document), { params: { page, size: 20 } }),
  edit: (dataset: string, document: string, segment: string, value: KnowledgeContentEdit) =>
    request.put<unknown, void>(`${path(dataset, document)}/segments/${segment}`, value)
}
