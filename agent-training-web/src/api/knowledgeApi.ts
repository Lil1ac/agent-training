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

/** 知识库接口使用后端统一配置的 API Key，与任务无关 */
const knowledgeApi = {
  listDatasets: (params?: { keyword?: string; page?: number; limit?: number }) => {
    return request.get<any, DatasetItem[]>('/knowledge/datasets', {
      params: params ?? {}
    })
  },

  getDataset: (datasetId: string) => {
    return request.get<any, DatasetItem>(`/knowledge/datasets/${datasetId}`)
  },

  listDocuments: (
    datasetId: string,
    params?: { keyword?: string; page?: number; limit?: number }
  ) => {
    return request.get<any, DocumentListResponse>(
      `/knowledge/datasets/${datasetId}/documents`,
      { params: params ?? {} }
    )
  },

  listSegments: (
    datasetId: string,
    documentId: string,
    params?: { page?: number; limit?: number }
  ) => {
    return request.get<any, SegmentListResponse>(
      `/knowledge/datasets/${datasetId}/documents/${documentId}/segments`,
      { params: params ?? {} }
    )
  }
}

export default knowledgeApi
