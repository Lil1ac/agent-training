import type { DraftSource } from '@/types/Practice'

/** 每个起点都有本机副本；修订号与未同步标记用于恢复中断的写入。 */
export function draftKey(user: string, task: string, version: string, source: DraftSource) {
  return ['practice', 'draft', 'v1', user, task, version, source].join(':')
}
export type Draft<T = unknown> = { graph: T; note: string; savedAt: number; revision?: number; pending?: boolean }
/** 旧版本的草稿没有修订号，服务端也有内容时保留两份交给学生选择。 */
export function chooseDraft(
  local: Pick<Draft, 'revision' | 'pending'> | null,
  remoteRevision: number,
  same: boolean
) {
  if (!local) return remoteRevision ? 'remote' : 'initial'
  if (!remoteRevision) return 'local'
  if (same || (local.pending === false && local.revision != null && local.revision <= remoteRevision))
    return 'remote'
  if (local.revision === remoteRevision) return 'local'
  return 'conflict'
}
export function getDraft<T = unknown>(key: string): Draft<T> | null {
  try {
    const value = JSON.parse(localStorage.getItem(key) || 'null')
    return value && Array.isArray(value.graph?.nodes) && Array.isArray(value.graph?.edges) ? value : null
  } catch {
    return null
  }
}
export function putDraft<T>(key: string, graph: T, note: string, revision?: number, pending?: boolean) {
  try {
    localStorage.setItem(key, JSON.stringify({ graph, note, savedAt: Date.now(), revision, pending }))
    return true
  } catch {
    return false
  }
}
