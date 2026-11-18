import { randomUUID } from './uuid.ts'
import { isChatWorkflow } from './workflowChatUtils.ts'
import { deepClone } from './workflowGraph.ts'

type EnvironmentValueType = 'string' | 'number' | 'secret'
type ConversationValueType =
  | 'string'
  | 'number'
  | 'boolean'
  | 'object'
  | 'array[string]'
  | 'array[number]'
  | 'array[boolean]'
  | 'array[object]'

export interface EnvironmentVariableItem {
  id?: string
  name: string
  value_type?: EnvironmentValueType | string
  value?: unknown
  description?: string
}

export interface ConversationVariableItem {
  id?: string
  name: string
  value_type?: ConversationValueType | string
  value?: unknown
  description?: string
}

export interface WorkflowFeatures {
  opening_statement?: string
  suggested_questions?: string[]
  suggested_questions_after_answer?: Record<string, unknown>
  speech_to_text?: Record<string, unknown>
  text_to_speech?: Record<string, unknown>
  retriever_resource?: Record<string, unknown>
  sensitive_word_avoidance?: Record<string, unknown>
  file_upload?: Record<string, unknown>
  [key: string]: unknown
}

interface NormalizeWorkflowOptions {
  base?: unknown
  graph: Record<string, unknown>
  appMode?: string
  features?: WorkflowFeatures
  environmentVariables?: EnvironmentVariableItem[]
  conversationVariables?: ConversationVariableItem[]
}

const ENV_TYPES = new Set(['string', 'number', 'secret'])
const CONVERSATION_TYPES = new Set([
  'string',
  'number',
  'boolean',
  'object',
  'array[string]',
  'array[number]',
  'array[boolean]',
  'array[object]'
])

export const HIDDEN_SECRET_VALUE = '[__HIDDEN__]'

function parseMaybeJson(raw: unknown): any {
  if (raw == null || raw === '') return null
  if (typeof raw !== 'string') return raw
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
}

function asRecord(raw: unknown): Record<string, unknown> {
  const parsed = parseMaybeJson(raw)
  return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {}
}

function workflowRoot(raw: unknown): Record<string, unknown> {
  const obj = asRecord(raw)
  const wrapped = obj.workflow
  if (wrapped && typeof wrapped === 'object' && !Array.isArray(wrapped)) {
    return wrapped as Record<string, unknown>
  }
  return obj
}

function workflowMetadataRoot(raw: unknown): Record<string, unknown> {
  const root = workflowRoot(raw)
  // 旧数据可能直接存了 graph（nodes/edges 在最外层），这种形态不应把 nodes/edges 复制到顶层 DSL。
  if (Array.isArray(root.nodes) || Array.isArray(root.edges)) return {}
  return root
}

function firstList(raw: unknown, key: string): unknown[] {
  const obj = asRecord(raw)
  const root = workflowRoot(raw)
  const direct = obj[key]
  const wrapped = root[key]
  if (Array.isArray(direct)) return direct
  if (Array.isArray(wrapped)) return wrapped
  return []
}

function firstRecord(raw: unknown, key: string): Record<string, unknown> {
  const obj = asRecord(raw)
  const root = workflowRoot(raw)
  const direct = obj[key]
  const wrapped = root[key]
  if (direct && typeof direct === 'object' && !Array.isArray(direct)) return direct as Record<string, unknown>
  if (wrapped && typeof wrapped === 'object' && !Array.isArray(wrapped)) return wrapped as Record<string, unknown>
  return {}
}

export function hasWorkflowTopLevelField(raw: unknown, key: string): boolean {
  const obj = asRecord(raw)
  const root = workflowRoot(raw)
  return Object.prototype.hasOwnProperty.call(obj, key) || Object.prototype.hasOwnProperty.call(root, key)
}

function normalizeValueType(type: string): string {
  // Dify 持久化类型区分 integer/float，编辑器统一展示 number，数值本身必须保留。
  if (type === 'integer' || type === 'float') return 'number'
  if (type === 'array') return 'array[string]'
  return type
}

function coerceValue(value: unknown, valueType: string): unknown {
  const type = normalizeValueType(valueType)
  if (type === 'number') {
    if (value === '' || value == null) return 0
    const n = Number(value)
    return Number.isFinite(n) ? n : 0
  }
  if (type === 'boolean') {
    if (typeof value === 'boolean') return value
    if (typeof value === 'string') return value === 'true'
    return Boolean(value)
  }
  if (type === 'object') {
    if (value && typeof value === 'object' && !Array.isArray(value)) return value
    const parsed = parseMaybeJson(value)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {}
  }
  if (type.startsWith('array[')) {
    const parsed = Array.isArray(value) ? value : parseMaybeJson(value)
    const list = Array.isArray(parsed) ? parsed : []
    if (type === 'array[number]') return list.map((v) => Number(v)).filter((v) => Number.isFinite(v))
    if (type === 'array[boolean]') return list.map((v) => (typeof v === 'boolean' ? v : String(v) === 'true'))
    if (type === 'array[object]') return list.filter((v) => v && typeof v === 'object' && !Array.isArray(v))
    return list.map((v) => String(v ?? ''))
  }
  return value == null ? '' : String(value)
}

export function createDefaultFeatures(appMode?: string): WorkflowFeatures {
  return {
    opening_statement: '',
    suggested_questions: [],
    suggested_questions_after_answer: { enabled: false },
    speech_to_text: { enabled: false },
    text_to_speech: { enabled: false },
    retriever_resource: { enabled: true },
    sensitive_word_avoidance: { enabled: false },
    file_upload: {
      enabled: false,
      allowed_file_types: ['image'],
      allowed_file_extensions: [],
      allowed_file_upload_methods: ['local_file', 'remote_url'],
      number_limits: 3
    },
    ...(isChatWorkflow(appMode) ? {} : {})
  }
}

export function readFeaturesFrom(raw: unknown, appMode?: string): WorkflowFeatures {
  return normalizeFeatures(firstRecord(raw, 'features'), appMode)
}

export function normalizeFeatures(features?: WorkflowFeatures | Record<string, unknown>, appMode?: string): WorkflowFeatures {
  const defaults = createDefaultFeatures(appMode)
  const input = features && typeof features === 'object' ? features : {}
  const fileUpload = { ...(defaults.file_upload || {}), ...((input.file_upload as Record<string, unknown>) || {}) }
  return {
    ...defaults,
    ...input,
    opening_statement: String(input.opening_statement ?? defaults.opening_statement ?? ''),
    suggested_questions: Array.isArray(input.suggested_questions)
      ? input.suggested_questions.map((q) => String(q ?? '')).filter(Boolean)
      : [],
    suggested_questions_after_answer: {
      ...(defaults.suggested_questions_after_answer || {}),
      ...((input.suggested_questions_after_answer as Record<string, unknown>) || {})
    },
    speech_to_text: {
      ...(defaults.speech_to_text || {}),
      ...((input.speech_to_text as Record<string, unknown>) || {})
    },
    text_to_speech: {
      ...(defaults.text_to_speech || {}),
      ...((input.text_to_speech as Record<string, unknown>) || {})
    },
    retriever_resource: {
      ...(defaults.retriever_resource || {}),
      ...((input.retriever_resource as Record<string, unknown>) || {})
    },
    sensitive_word_avoidance: {
      ...(defaults.sensitive_word_avoidance || {}),
      ...((input.sensitive_word_avoidance as Record<string, unknown>) || {})
    },
    file_upload: {
      ...fileUpload,
      allowed_file_types: Array.isArray(fileUpload.allowed_file_types) ? fileUpload.allowed_file_types : ['image'],
      allowed_file_extensions: Array.isArray(fileUpload.allowed_file_extensions) ? fileUpload.allowed_file_extensions : [],
      allowed_file_upload_methods: Array.isArray(fileUpload.allowed_file_upload_methods)
        ? fileUpload.allowed_file_upload_methods
        : ['local_file', 'remote_url'],
      number_limits: Number(fileUpload.number_limits ?? 3) || 3
    }
  }
}

export function normalizeEnvironmentVariables(list?: EnvironmentVariableItem[]): EnvironmentVariableItem[] {
  if (!Array.isArray(list)) return []
  const seen = new Set<string>()
  return list
    .map((item) => {
      const name = String(item?.name ?? '').trim()
      const rawType = normalizeValueType(String(item?.value_type ?? 'string'))
      const valueType = (ENV_TYPES.has(rawType) ? rawType : 'string') as EnvironmentValueType
      return {
        id: item.id || randomUUID(),
        name,
        value_type: valueType,
        value: coerceValue(item.value, valueType),
        description: String(item.description ?? '')
      }
    })
    .filter((item) => {
      if (!item.name || seen.has(item.name)) return false
      seen.add(item.name)
      return true
    })
}

export function normalizeConversationVariables(list?: ConversationVariableItem[], appMode?: string): ConversationVariableItem[] {
  if (!isChatWorkflow(appMode) || !Array.isArray(list)) return []
  const seen = new Set<string>()
  return list
    .map((item) => {
      const name = String(item?.name ?? '').trim()
      const rawType = normalizeValueType(String(item?.value_type ?? 'string'))
      const valueType = (CONVERSATION_TYPES.has(rawType) ? rawType : 'string') as ConversationValueType
      return {
        id: item.id || randomUUID(),
        name,
        value_type: valueType,
        value: coerceValue(item.value, valueType),
        description: String(item.description ?? '')
      }
    })
    .filter((item) => {
      if (!item.name || seen.has(item.name)) return false
      seen.add(item.name)
      return true
    })
}

export function readEnvironmentVariablesFrom(raw: unknown): EnvironmentVariableItem[] {
  return normalizeEnvironmentVariables(firstList(raw, 'environment_variables') as EnvironmentVariableItem[])
}

export function readConversationVariablesFrom(raw: unknown, appMode?: string): ConversationVariableItem[] {
  return normalizeConversationVariables(firstList(raw, 'conversation_variables') as ConversationVariableItem[], appMode)
}

export function normalizeWorkflowForDify(options: NormalizeWorkflowOptions): Record<string, unknown> {
  const root = workflowMetadataRoot(options.base)
  const graph = deepClone(options.graph || {})
  return {
    ...deepClone(root),
    graph,
    features: normalizeFeatures(options.features ?? readFeaturesFrom(options.base, options.appMode), options.appMode),
    environment_variables: normalizeEnvironmentVariables(
      options.environmentVariables ?? readEnvironmentVariablesFrom(options.base)
    ),
    conversation_variables: normalizeConversationVariables(
      options.conversationVariables ?? readConversationVariablesFrom(options.base, options.appMode),
      options.appMode
    )
  }
}
