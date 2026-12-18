import request from '@/utils/request'
import type { KnowledgeSegment } from './knowledgeContentApi'

interface Page<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface DatasetItem {
  id: string
  name: string
  description?: string
  indexingTechnique?: 'high_quality' | 'economy'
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
  name: string
  syncStatus: string
  createdAt: number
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
  indexingTechnique: 'economy'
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
  fileName: string
  syncStatus?: string
  syncError?: string
}

/** 后端决定可用格式，画布不猜测当前部署是否已配置隔离解析器。 */
const knowledgeApi = {
  extractPracticeText: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return request.post<unknown, {text:string;pages:number;format:string}>('/knowledge/student/extract-text', form, { timeout: 90000 })
  },
  uploadFormats: () => request.get<unknown, string[]>('/knowledge/student/upload-formats'),
  getSettings: (userId: string, datasetId: string) => request.get<unknown, KnowledgeSettingsView>(
    `/knowledge/student/datasets/${datasetId}/settings`, { params: { userId } }),
  saveSettings: (userId: string, datasetId: string, settings: KnowledgeDatasetSettings) => request.put<unknown, void>(
    `/knowledge/student/datasets/${datasetId}/settings`, settings, { params: { userId } }),
  rebuild: (userId: string, datasetId: string) => request.post<unknown, void>(
    `/knowledge/student/datasets/${datasetId}/rebuild`, null, { params: { userId } }),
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
    file: File
  ) => {
    const form = new FormData()
    form.append('file', file)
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

  listDocuments: (
    datasetId: string,
    params?: { keyword?: string; page?: number; size?: number; userId?: string }
  ) => {
    return request.get<unknown, Page<DocumentItem>>(
      `/knowledge/datasets/${datasetId}/documents`,
      { params: params ?? {} }
    )
  },

  listSegments: (
    datasetId: string,
    documentId: string,
    params?: { page?: number; size?: number; userId?: string }
  ) => {
    return request.get<unknown, Page<KnowledgeSegment>>(
      `/knowledge/datasets/${datasetId}/documents/${documentId}/segments`,
      { params: params ?? {} }
    )
  }
}

export default knowledgeApi
