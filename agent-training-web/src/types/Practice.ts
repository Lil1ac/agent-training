export interface PracticeSettings {
  code: string
  inputFormat: string
  outputFormat: string
  hints: string[]
  solution?: string
  solutionGraph?: Record<string,unknown>|null
  maxSteps?: number | null
  maxTools?: number | null
  maxModels?: number | null
  maxMillis?: number | null
  maxTokens?: number | null
}
export interface PracticeSample {
  dialogue?:string[]|null
  index: number
  name: string
  inputs: Record<string, string>
  expected: string
  weight: number
  action?: string
  exactTools?: number | null
}
export interface PracticeProblem {
  datasetId?: string | null
  settings: PracticeSettings
  samples: PracticeSample[]
  totalCases: number
  totalWeight: number
}
export type StartFrom = 'starter' | 'blank'
export type DraftSource = StartFrom | 'solution'
export interface CloudDraft {
  versionId: string
  revision: number
  graph?: {
    nodes: any[]
    edges: any[]
    flowVersion: string
    viewport?: { x: number; y: number; zoom: number } | null
  } | null
  note: string
}
export interface PracticeFavorite {
  taskId: string
  active: boolean
  revision: number
}
export type Verdict = 'PASSED' | 'FAILED' | 'RUNNING' | 'PENDING' | 'ERROR'
export interface PracticeAttempt {
  runId: string
  taskId: string
  versionId: string
  userId: string
  code: string
  title: string
  source: StartFrom
  submittedAt: string
  status: Verdict
  passed: number
  total: number
  score: number | null
}
export interface PracticeCaseStats {
  versionId: string
  index: number
  name: string
  sample: boolean
  weight: number
  passed: number
  attempts: number
}
export interface PracticeFrame {
  exchange?:number|null
  nodeId: string
  type: string
  owner?: string | null
  index?: number | null
  phase?: string | null
  turn?: number | null
  status: string
  millis: number
  inputs?: string | null
  output?: string | null
  hint?: string | null
  inputTokens?: number | null
  outputTokens?: number | null
}
export interface PracticeUsage {
  steps: number
  models: number
  tools: number
  millis: number
  inputTokens: number
  outputTokens: number
  measuredModels: number
  replay: PracticeFrame[]
  truncated: boolean
  stopped?: string | null
}
export interface PracticeOutcome {
  usage?: PracticeUsage | null
  index: number
  weight: number
  status: Verdict
  sample?: PracticeSample | null
  output?: string | null
  checks: { code: string; status: Verdict; message: string }[]
}
export interface PracticeReport {
  previousId?: string | null
  attempt: PracticeAttempt
  cases: PracticeOutcome[]
  graph: Record<string, unknown>
}
export interface PracticeProgress {
  latest: PracticeAttempt
  best: number | null
  attempts: number
}
export interface PracticeStanding {
  rank: number
  alias: string
  mine: boolean
  solved: number
  points: number
}
export interface PracticeCaseProof {
  index: number
  name: string
  sample: boolean
  status: 'PASSED' | 'NOT_PASSED' | 'UNKNOWN' | 'UNTESTED'
  checkedAt?: string
}
export interface PracticeVerification {
  draft: PracticeCaseProof[]
  published: PracticeCaseProof[]
  sameChecks: boolean
}
export interface PracticeTemplate {
  material?: string | null
  code: string
  name: string
  description: string
  difficulty: string
  tags: string[]
  needsModel: boolean
  samples: number
  total: number
}
export interface PracticeDraft {
  id: string
  name: string
  code?: string
  publishedCode?: string
  difficulty: string
  versionId?: string
  status: 'PUBLISHED' | 'DRAFT'
  total: number
  updatedAt: string
}
export interface PracticeAnswer {
  versionId: string
  graph: Record<string, unknown>
  runId?: string
  source: StartFrom
}
