import request from '@/utils/request'

export interface DatasetItem {
  id: string
  name: string
  description?: string
  provider?: string
  permission?: string
  indexing_technique?: string
  document_count?: number
  word_count?: number
  embedding_model?: string
  embedding_model_provider?: string
  created_at?: number
  updated_at?: number
  visibility?: 'PRIVATE' | 'TEACHER_SHARED'
  manageable?: boolean
  sourceTaskId?: string
  syncStatus?: string
  syncError?: string
  generation?: number
  rebuilding?: boolean
  readyDocuments?: number
  totalDocuments?: number
}

export interface DocumentItem {
  id: string
  name?: string
  position?: number
  data_source_type?: string
  indexing_status?: string
  display_status?: string
  word_count?: number
  tokens?: number
  enabled?: boolean
  created_at?: number
}

export interface SegmentItem {
  id: string
  document_id?: string
  content?: string
  answer?: string
  word_count?: number
  tokens?: number
  status?: string
  enabled?: boolean
}

export interface DocumentListResponse {
  data?: DocumentItem[]
  total?: number
  page?: number
  limit?: number
  has_more?: boolean
}

export interface SegmentListResponse {
  data?: SegmentItem[]
  total?: number
  page?: number
  limit?: number
  has_more?: boolean
}

export interface CreateStudentDatasetPayload {
  name: string
  description?: string
  sourceTaskId?: string
  sharedForGrading?: boolean
  settings: KnowledgeDatasetSettings
}

export interface KnowledgeDatasetSettings {
  indexingTechnique: 'high_quality' | 'economy'
  embeddingModelId?: string | null
  searchMethod: 'semantic_search' | 'full_text_search' | 'hybrid_search' | 'keyword_search'
  topK: number
  scoreThresholdEnabled: boolean
  scoreThreshold: number
  rerankingEnable: boolean
  rerankingModelId?: string | null
  processing: StudentDocumentUploadOptions
}

export interface KnowledgeSettingsView {
  settings: KnowledgeDatasetSettings
  generation: number
  rebuilding: boolean
  totalDocuments: number
  readyDocuments: number
  failedDocuments: number
}

export const defaultKnowledgeSettings = (): KnowledgeDatasetSettings => ({
  indexingTechnique: 'high_quality', searchMethod: 'semantic_search', topK: 4,
  scoreThresholdEnabled: false, scoreThreshold: 0.5, rerankingEnable: false,
  processing: { docForm: 'text_model', docLanguage: 'Chinese', processRuleMode: 'automatic',
    separator: '\\n', maxTokens: 500, chunkOverlap: 50, removeExtraSpaces: true,
    removeUrlsEmails: false, removeStopwords: false, parentMode: 'paragraph',
    subchunkSeparator: '\\n', subchunkMaxTokens: 200, subchunkOverlap: 20 }
})

export interface StudentDatasetRecord {
  id?: string
  userId?: string
  datasetId: string
  datasetName: string
  description?: string
  sourceTaskId?: string
  visibility: 'PRIVATE' | 'TEACHER_SHARED'
  syncStatus?: string
  syncError?: string
}

export interface StudentDatasetDocumentRecord {
  id?: string
  userId?: string
  datasetId: string
  documentId?: string
  batch?: string
  fileName: string
  indexingStatus?: string
  syncStatus?: string
  syncError?: string
}

export interface StudentDocumentUploadOptions {
  indexingTechnique?: 'high_quality' | 'economy'
  docForm?: 'text_model' | 'hierarchical_model' | 'qa_model'
  docLanguage?: 'Chinese' | 'English'
  processRuleMode?: 'automatic' | 'custom' | 'hierarchical'
  removeExtraSpaces?: boolean
  removeUrlsEmails?: boolean
  removeStopwords?: boolean
  separator?: string
  maxTokens?: number
  chunkOverlap?: number
  parentMode?: 'full-doc' | 'paragraph'
  subchunkSeparator?: string
  subchunkMaxTokens?: number
  subchunkOverlap?: number
}

export interface IndexingStatusItem {
  id?: string
  indexing_status?: string
  completed_segments?: number
  total_segments?: number
  error?: string
}

export interface IndexingStatusResponse {
  data?: IndexingStatusItem[]
}

/** 平台保存资料和配置；Dify 仅接收后台运行副本。 */
const knowledgeApi = {
  getSettings: (userId: string, datasetId: string) => request.get<unknown, KnowledgeSettingsView>(
    `/knowledge/student/datasets/${datasetId}/settings`, { params: { userId } }),
  saveSettings: (userId: string, datasetId: string, settings: KnowledgeDatasetSettings) => request.put<unknown, void>(
    `/knowledge/student/datasets/${datasetId}/settings`, settings, { params: { userId } }),
  rebuild: (userId: string, datasetId: string) => request.post<unknown, void>(
    `/knowledge/student/datasets/${datasetId}/rebuild`, null, { params: { userId } }),
  listDatasets: (params?: { keyword?: string; page?: number; limit?: number }) => {
    return request.get<any, DatasetItem[]>('/knowledge/datasets', {
      params: params ?? {}
    })
  },

  listStudentDatasets: (params: { userId: string; taskId?: string }) => {
    return request.get<any, DatasetItem[]>('/knowledge/student/datasets', {
      params
    })
  },

  createStudentDataset: (userId: string, payload: CreateStudentDatasetPayload) => {
    return request.post<any, StudentDatasetRecord>('/knowledge/student/datasets', payload, {
      params: { userId }
    })
  },

  uploadStudentDocument: (
    userId: string,
    datasetId: string,
    file: File,
    options?: StudentDocumentUploadOptions
  ) => {
    const form = new FormData()
    form.append('file', file)
    if (options) form.append('options', JSON.stringify(options))
    return request.post<any, StudentDatasetDocumentRecord>(
      `/knowledge/student/datasets/${datasetId}/documents/upload`,
      form,
      { params: { userId } }
    )
  },

  listStudentUploadRecords: (userId: string, datasetId: string) => {
    return request.get<any, StudentDatasetDocumentRecord[]>(
      `/knowledge/student/datasets/${datasetId}/documents/uploads`,
      { params: { userId } }
    )
  },

  deleteStudentDataset: (userId: string, datasetId: string) => {
    return request.delete<any, void>(`/knowledge/student/datasets/${datasetId}`, {
      params: { userId }
    })
  },

  retryDataset: (userId: string, datasetId: string) => request.post<any, void>(
    `/knowledge/student/datasets/${datasetId}/retry`, null, { params: { userId } }
  ),

  retryDocument: (userId: string, datasetId: string, documentId: string) => request.post<any, void>(
    `/knowledge/student/datasets/${datasetId}/documents/${documentId}/retry`, null, { params: { userId } }
  ),

  deleteStudentDocument: (userId: string, datasetId: string, documentId: string) => {
    return request.delete<any, void>(`/knowledge/student/datasets/${datasetId}/documents/${documentId}`, {
      params: { userId }
    })
  },

  getStudentDocumentIndexingStatus: (userId: string, datasetId: string, batch: string) => {
    return request.get<any, IndexingStatusResponse>(
      `/knowledge/student/datasets/${datasetId}/documents/${batch}/indexing-status`,
      { params: { userId } }
    )
  },

  getDataset: (datasetId: string) => {
    return request.get<any, DatasetItem>(`/knowledge/datasets/${datasetId}`)
  },

  listDocuments: (
    datasetId: string,
    params?: { keyword?: string; page?: number; limit?: number; userId?: string }
  ) => {
    return request.get<any, DocumentListResponse>(
      `/knowledge/datasets/${datasetId}/documents`,
      { params: params ?? {} }
    )
  },

  listSegments: (
    datasetId: string,
    documentId: string,
    params?: { page?: number; limit?: number; userId?: string }
  ) => {
    return request.get<any, SegmentListResponse>(
      `/knowledge/datasets/${datasetId}/documents/${documentId}/segments`,
      { params: params ?? {} }
    )
  }
}

export default knowledgeApi
