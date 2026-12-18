import request from '@/utils/request'
import type { PracticeJobRequest, PracticeJob, AuthoringReport } from '@/views/practice/practiceJobs'
import type { GenericGradingCase, PracticeScenario } from './taskManageApi'
import type {
  PracticeCaseStats,
  DraftSource,
  CloudDraft,
  PracticeFavorite,
  PracticeAnswer,
  PracticeAttempt,
  PracticeOutcome,
  PracticeUsage,
  PracticeProgress,
  PracticeReport,
  PracticeStanding,
  PracticeTemplate,
  PracticeVerification,
  PracticeDraft
} from '@/types/Practice'

interface Page<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}
const manage = '/task/manage/practice'
const base = '/lab/practice'
const secure = { sensitive: true, silentError: true }
export default {
  startJobs: (data: PracticeJobRequest, signal?: AbortSignal) =>
    request.post<unknown, PracticeJob[]>(manage + '/jobs', data, { ...secure, signal }),
  jobs: (taskId?: string, signal?: AbortSignal) =>
    request.get<unknown, PracticeJob[]>(manage + '/jobs', { ...secure, signal, params: { taskId } }),
  job: (id: string, signal?: AbortSignal) =>
    request.get<unknown, AuthoringReport>(manage + '/jobs/' + id, { ...secure, signal }),
  controlJob: (id: string, action: 'resume' | 'stop') =>
    request.post<unknown, PracticeJob>(manage + '/jobs/' + id + '/' + action, null, secure),
  scenarios: (data: { name: string; input: string; public: boolean; scenario: PracticeScenario; variants: boolean }) =>
    request.post<unknown, GenericGradingCase[]>(manage + '/scenarios', { ...data, mode: 'environment' }, secure),
  workspace: (task:string, versionId:string, source:DraftSource,signal?:AbortSignal) =>
    request.get<unknown,CloudDraft>(base+'/'+task+'/drafts/'+source,{...secure,signal,params:{versionId}}),
  saveWorkspace: (task:string, source:DraftSource, draft:CloudDraft) =>
    request.put<unknown,{revision:number}>(base+'/'+task+'/drafts/'+source,draft,secure),
  favorites: (signal?:AbortSignal) => request.get<unknown,PracticeFavorite[]>(base+'/favorites',{...secure,signal}),
  star: (task:string, active:boolean, revision:number) =>
    request.put<unknown,PracticeFavorite>(base+'/favorites/'+task,{active,revision},secure),
  experiment:(task:string,versionId:string,graph:unknown,inputs:Record<string,unknown>,signal?:AbortSignal)=>
    request.post<unknown,{succeeded:boolean;outputs:unknown;usage:PracticeUsage}>(base+'/'+task+'/sandbox',
      {versionId,graph,inputs},{...secure,signal,timeout:90000}),
  history: (page = 1, taskId?: string, pageSize = 20, signal?: AbortSignal) =>
    request.get<unknown, Page<PracticeAttempt>>(base + '/history', {
      ...secure,
      signal,
      params: { page, pageSize, taskId }
    }),
  report: (runId: string, signal?: AbortSignal) =>
    request.get<unknown, PracticeReport>(base + '/history/' + runId, { ...secure, signal }),
  progress: (signal?: AbortSignal) =>
    request.get<unknown, PracticeProgress[]>(base + '/progress', { ...secure, signal }),
  standings: (page = 1, signal?: AbortSignal) =>
    request.get<unknown, Page<PracticeStanding>>(base + '/standings', {
      ...secure,
      signal,
      params: { page, pageSize: 30 }
    }),
  submit: (task: string, answer: PracticeAnswer) =>
    request.post<unknown, string>(base + '/' + task + '/submit', answer, secure),
  sample: (task: string, sample: number, answer: PracticeAnswer, signal?: AbortSignal) =>
    request.post<unknown, PracticeOutcome>(base + '/' + task + '/samples/' + sample, answer, {
      ...secure,
      timeout: 155000,
      signal
    }),
  verification: (id: string, signal?: AbortSignal) =>
    request.get<unknown, PracticeVerification>('/task/manage/'+id+'/generic-grading/verification', {...secure, signal}),
  extensions: () => request.get<unknown, PracticeTemplate[]>(manage + '/extensions', secure),
  templates: () => request.get<unknown, PracticeTemplate[]>(manage + '/templates', secure),
  drafts: () => request.get<unknown, PracticeDraft[]>(manage, secure),
  copy: (id: string, code: string) => request.post<unknown, string>(manage + '/' + id + '/copy', { code }, secure),
  create: (data: { source: string; code: string; provider?: string; model?: string; datasetId?: string }) =>
    request.post<unknown, string>(manage, data, secure),
  generate: (requirement: string, modelId?: string, signal?: AbortSignal) =>
    request.post<unknown, string>(manage + '/generate', { requirement, modelId }, {
      ...secure, signal, timeout: 65_000
    }),
  caseStats: (task: string, signal?: AbortSignal) =>
    request.get<unknown, PracticeCaseStats[]>(base + '/teacher/' + task + '/cases', { ...secure, signal }),
  teacher: (task: string, page: number, signal?: AbortSignal) =>
    request.get<unknown, Page<PracticeAttempt>>(base + '/teacher/' + task, {
      ...secure,
      signal,
      params: { page, pageSize: 100 }
    })
}
