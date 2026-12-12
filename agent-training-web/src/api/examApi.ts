import request from '@/utils/request'
import type { EvaluationStatus } from './labApi'

export interface TestSummary {
  id: string
  title: string
  questionCount: number
  maxPoints: number
}
export interface QuestionChoice {
  id: string
  name: string
}
export interface ExamQuestion {
  taskId: string
  title: string
  maxPoints: number
  submittedRunId?: string | null
  points?: number | null
  status?: EvaluationStatus | null
}
export interface ExamPaper {
  id: string
  title: string
  startsAt: string
  endsAt?: string | null
  freezeAt?: string | null
  publicTest: boolean
  finalizedAt?: string | null
  teacher: boolean
  seat?: number | null
  questions: ExamQuestion[]
}
export interface RankRow {
  seat: number
  score: number
  graded: number
  rank: number
}
export interface Board {
  top: RankRow[]
  mine?: RankRow | null
  frozen: boolean
  finalized: boolean
}
export interface ScriptRow {
  seat: number
  taskId: string
  title: string
  submittedRunId: string
  points?: number
  status?: EvaluationStatus | null
  retryable: boolean
}
export interface PublishTest {
  title: string
  questions: { taskId: string; maxPoints: number }[]
}
const root = (id: string) => `/lab/tests/${id}`
type Catalog = { items: TestSummary[]; total: number; page: number; pageSize: number }
export const examApi = {
  list: (managed: boolean, page: number) =>
    request.get<unknown, Catalog>(managed ? '/task/tests/managed' : '/task/tests', {
      params: { page, size: 24 }, silentError: true
    }),
  choices: () => request.get<unknown, QuestionChoice[]>('/task/tests/questions', { silentError: true }),
  publish: (paper: PublishTest) => request.post<unknown, string>('/task/tests', paper, { silentError: true }),
  paper: (id: string) => request.get<unknown, ExamPaper>(root(id), { silentError: true }),
  join: (id: string) => request.post<unknown, number>(root(id) + '/join'),
  board: (id: string) => request.get<unknown, Board>(root(id) + '/board', { silentError: true }),
  scripts: (id: string, page: number) =>
    request.get<unknown, { items: ScriptRow[]; total: number }>(root(id) + '/submissions', {
      params: { page, size: 25 }, silentError: true
    }),
  retry: (id: string, run: string) => request.post(root(id) + '/submissions/' + run + '/retry'),
  finalize: (id: string) => request.post(root(id) + '/finalize')
}
export const points = (value?: number | null) => (value == null ? '待核分' : String(value / 100))
export const examTime = (value: string) =>
  new Date(value).toLocaleString('zh-CN', { hour12: false })
