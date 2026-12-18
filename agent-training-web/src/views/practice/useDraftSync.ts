import { computed, ref, type Ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { stableStringify } from '@/utils/workflowGraph'
import { validateWorkflowGraph, type generateDiff } from '@/utils/workflowSerializer'
import api from '@/api/practiceApi'
import type { CloudDraft, DraftSource } from '@/types/Practice'
import { draftKey, getDraft, putDraft, chooseDraft } from './drafts'
type Graph = ReturnType<typeof generateDiff>
type Snapshot = { graph: Graph; note: string }
type State = 'reading' | 'local' | 'syncing' | 'saved' | 'offline' | 'conflict'

/** 单个编辑器按顺序提交。网络返回过程中产生的新修改只能基于刚确认的修订继续保存。 */
export function useDraftSync(source: DraftSource, saved: Ref<boolean>, current: () => string) {
  let key = '',
    actor = '',
    task = '',
    version = '',
    revision = 0
  let pending: Snapshot | undefined,
    accepted = '',
    latest = ''
  let operation: Promise<void> | undefined, timer: ReturnType<typeof setTimeout> | undefined
  const state = ref<State>('reading')
  const reason = ref('')
  const status = computed(
    () =>
      ({
        reading: '读取草稿中',
        local: '等待同步',
        syncing: '正在同步',
        saved: '已同步',
        offline: saved.value ? '仅本机 · 重试' : '保存失败 · 重试',
        conflict: '选择草稿版本'
      })[state.value]
  )
  const active = () => actor === current()
  function local(value: Snapshot, dirty: boolean) {
    if (!active()) return
    saved.value = putDraft(key, value.graph, value.note, revision, dirty)
  }
  async function open(userId: string, taskId: string, versionId: string) {
    actor = userId
    task = taskId
    version = versionId
    key = draftKey(actor, task, version, source)
    let draft = getDraft<Graph>(key)
    if (draft && !validateWorkflowGraph(draft.graph)) draft = null
    try {
      const remote = await api.workspace(task, version, source)
      if (!active()) return
      const cloud =
        remote.graph && validateWorkflowGraph(remote.graph)
          ? { graph: remote.graph, note: remote.note }
          : undefined
      if (remote.revision && !cloud) throw new Error('服务器草稿格式无效，请保留本机版本')
      const same =
        cloud && draft && stableStringify(cloud) === stableStringify({ graph: draft.graph, note: draft.note })
      const choice = chooseDraft(draft, remote.revision, !!same)
      revision = choice === 'conflict' ? draft?.revision || 0 : remote.revision
      state.value = choice === 'conflict' ? 'conflict' : 'local'
      if (choice === 'remote' && cloud) {
        accepted = latest = stableStringify(cloud)
        state.value = 'saved'
        local(cloud, false)
        return cloud
      }
    } catch (e) {
      revision = draft?.revision || 0
      state.value = 'offline'
      reason.value = message(e)
    }
    return draft || undefined
  }
  function message(e: unknown) {
    return e instanceof Error ? e.message : '暂时无法同步草稿'
  }
  function queue(graph: Graph, note: string) {
    if (!key || !active()) return
    const value = { graph, note }
    const digest = stableStringify(value)
    if (digest === latest) return
    latest = digest
    if (!operation && digest === accepted && state.value !== 'conflict') {
      pending = undefined
      state.value = 'saved'
      local(value, false)
      return
    }
    pending = value
    local(value, true)
    if (state.value === 'conflict' || state.value === 'offline') return
    state.value = 'local'
    clearTimeout(timer)
    timer = setTimeout(() => void drain(), 680)
  }
  async function write() {
    while (pending && active() && state.value !== 'conflict') {
      const value: Snapshot = pending
      state.value = 'syncing'
      try {
        const result = await api.saveWorkspace(task, source, { ...value, versionId: version, revision })
        if (!active()) return
        revision = result.revision
        accepted = stableStringify(value)
        if (value === pending || latest === accepted) {
          pending = undefined
          local(value, false)
          state.value = 'saved'
          reason.value = ''
        } else local(pending, true)
      } catch (e: any) {
        reason.value = message(e)
        const conflict = e?.code === 'draft_conflict' || e?.response?.data?.error?.code === 'draft_conflict'
        state.value = conflict ? 'conflict' : 'offline'
        return
      }
    }
  }
  async function drain() {
    clearTimeout(timer)
    if (!operation) operation = write().finally(() => (operation = undefined))
    await operation
  }
  async function resolve(load: (data: Snapshot) => void) {
    if (!active()) return
    await drain()
    if (state.value === 'saved') {
      ElMessage.success('画布与笔记已同步')
      return
    }
    if (!pending) return
    try {
      const remote: CloudDraft = await api.workspace(task, version, source)
      if (!active() || !pending) return
      const cloud = remote.graph ? { graph: remote.graph, note: remote.note } : undefined
      if (cloud && stableStringify(cloud) === latest) {
        revision = remote.revision
        accepted = latest
        local(cloud, false)
        pending = undefined
        state.value = 'saved'
        return
      }
      if (cloud && remote.revision !== revision) {
        state.value = 'conflict'
        const describe = (v: Snapshot) =>
          v.graph.nodes.length + ' 个节点、' + v.graph.edges.length + ' 条连线、笔记 ' + v.note.length + ' 字'
        const choice = await ElMessageBox.confirm(
          '本机有 ' +
            describe(pending) +
            '。服务器第 ' +
            remote.revision +
            ' 版有 ' +
            describe(cloud) +
            '。所选版本将替换另一份画布和笔记，关闭窗口可暂不处理。',
          '同一草稿有两份修改',
          {
            distinguishCancelAndClose: true,
            confirmButtonText: '保留本机版',
            cancelButtonText: '使用服务器版',
            type: 'warning'
          }
        ).catch((action: string) => action)
        if (choice === 'close' || !active()) return
        revision = remote.revision
        if (choice === 'cancel') {
          pending = undefined
          accepted = latest = stableStringify(cloud)
          local(cloud, false)
          load(cloud)
          state.value = 'saved'
          return
        }
      }
      state.value = 'local'
      await drain()
      if (pending) ElMessage.warning(reason.value || '草稿暂未同步')
      else ElMessage.success('画布与笔记已同步')
    } catch (e) {
      ElMessage.warning(message(e))
    }
  }
  return { state, status, reason, open, queue, drain, resolve }
}
