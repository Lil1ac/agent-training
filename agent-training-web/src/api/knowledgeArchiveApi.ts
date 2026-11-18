import request from '@/utils/request'

export interface ArchivedKnowledgeDocument {
  id: string
  datasetId: string
  documentId: string
  fileName: string
  sourceType: string
  archiveStatus: 'stored' | 'external_source' | 'missing_source' | 'over_limit'
  contentSize?: number
}

const base = '/knowledge/archive'

export const knowledgeArchiveApi = {
  list: (keyword: string, page: number, size: number) =>
    request.get<unknown, { items: ArchivedKnowledgeDocument[]; total: number }>(base, { params: { keyword, page, size } }),
  original: (datasetId: string, documentId: string) =>
    request.get<unknown, Blob>(`${base}/datasets/${encodeURIComponent(datasetId)}/documents/${encodeURIComponent(documentId)}/original`,
      { responseType: 'blob', timeout: 30_000 })
}

export async function downloadKnowledgeOriginal(datasetId: string, documentId: string, fileName: string) {
  const file = await knowledgeArchiveApi.original(datasetId, documentId)
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}
