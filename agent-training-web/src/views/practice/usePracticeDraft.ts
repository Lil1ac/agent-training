import { computed, ref, watch, onBeforeUnmount, type ComputedRef } from 'vue'
import { ElMessageBox } from 'element-plus'
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { useDraftSync } from './useDraftSync'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff, processGraphData } from '@/utils/workflowSerializer'
import { deepClone } from '@/utils/workflowGraph'
import type { Task } from '@/types/Task'
import type { StartFrom } from '@/types/Practice'
import { draftKey, getDraft, putDraft } from './drafts'

type Graph = ReturnType<typeof generateDiff>

export function usePracticeDraft(
  user: ComputedRef<string>,
  task: ComputedRef<Task | null>,
  source: StartFrom,
  onReplace: () => void
) {
  const store = useTaskStore()
  const note = ref(''),
    ready = ref(false),
    saved = ref(false)
  const backward = ref<Graph[]>([]),
    forward = ref<Graph[]>([])
  const undoable = computed(() => backward.value.length > 0),
    redoable = computed(() => forward.value.length > 0)
  let prior: Graph | undefined, timer: ReturnType<typeof setTimeout> | undefined, stop: (() => void) | undefined
  const sync = useDraftSync(source, saved, () => user.value)
  let opening = false,
    disposed = false

  function replace(graph: Graph) {
    prior = deepClone(graph)
    store.setTaskData(deepClone(graph), undefined, [])
    store.setStepPolicy(null)
    onReplace()
  }
  // 同一个编辑动作会依次更新节点、字段、连线。等当前批变化完成后再记一次撤销快照。
  function flush() {
    clearTimeout(timer)
    if (!ready.value) return
    const graph = deepClone(generateDiff())
    if (
      prior &&
      (JSON.stringify(graph.nodes) !== JSON.stringify(prior.nodes) ||
        JSON.stringify(graph.edges) !== JSON.stringify(prior.edges))
    ) {
      backward.value = [...backward.value.slice(-29), prior]
      forward.value = []
    }
    prior = graph
    sync.queue(graph, note.value)
  }
  function schedule() {
    if (!ready.value) return
    clearTimeout(timer)
    timer = setTimeout(flush, 320)
  }
  function initial() {
    const base = deepClone(processGraphData(task.value?.templateGraph)) as Graph
    if (source === 'starter') return base
    const start = base.nodes.find((n) => n.data?.type === 'start')
    return {
      flowVersion: base.flowVersion,
      nodes: start ? [{ ...start, position: { x: 96, y: 180 } }] : [],
      edges: []
    }
  }
  async function initialize() {
    if (!task.value?.publishedVersionId || !user.value || ready.value || opening) return
    opening = true
    const id = task.value.id,
      version = task.value.publishedVersionId,
      actor = user.value
    const draft = await sync.open(actor, id, version)
    if (disposed || actor !== user.value || task.value?.id !== id || task.value?.publishedVersionId !== version)
      return
    // 先保存已有服务器进度的本机副本，避免第一次选择自主搭建后把它覆盖掉。
    const starter = draftKey(user.value, task.value.id, task.value.publishedVersionId, 'starter')
    if (source === 'blank' && !getDraft(starter)) putDraft(starter, generateDiff(), '')
    if (draft) replace(draft.graph)
    else if (source === 'blank') replace(initial())
    note.value = draft?.note || ''
    ready.value = true
    flush()
    const unsubscribe = store.$subscribe(schedule, { flush: 'post' })
    // 分两次操作完成的“拖入节点”和“添加连线”应分别撤销。输入框仍然合并连续输入。
    const stopStructure = watch(
      [() => store.addedNodes.length, () => store.deletedNodes.length, () => store.currentEdges.length],
      flush,
      { flush: 'post' }
    )
    stop = () => {
      unsubscribe()
      stopStructure()
    }
    window.addEventListener('pagehide', exit)
    window.addEventListener('online', exit)
    window.addEventListener('keydown', shortcut)
  }
  function undo() {
    flush()
    const target = backward.value.pop()
    if (!prior || !target) return
    forward.value.push(prior)
    replace(target)
    flush()
  }
  function redo() {
    flush()
    const target = forward.value.pop()
    if (!prior || !target) return
    backward.value.push(prior)
    replace(target)
    flush()
  }
  function shortcut(e: KeyboardEvent) {
    if (!(e.ctrlKey || e.metaKey) || e.altKey || e.defaultPrevented) return
    if (
      e.target instanceof Element &&
      e.target.closest('input,textarea,select,[contenteditable=true],.el-dialog,.el-drawer')
    )
      return
    const k = e.key.toLowerCase()
    if (k !== 'z' && k !== 'y') return
    e.preventDefault()
    if (k === 'y' || e.shiftKey) redo()
    else undo()
  }
  async function reset() {
    try {
      await ElMessageBox.confirm('将恢复所选起点的画布，保留实验笔记。可通过撤销还原。', '重置当前草稿')
    } catch {
      return
    }
    if (!ready.value) return
    flush()
    if (prior) backward.value.push(prior)
    forward.value = []
    replace(initial())
    flush()
  }
  async function exit() {
    if (!ready.value) return
    flush()
    await sync.drain()
  }
  async function save() {
    if (!ready.value) return
    flush()
    await sync.resolve((value) => {
      backward.value = []
      forward.value = []
      replace(value.graph)
      note.value = value.note
    })
  }
  onBeforeRouteLeave(exit)
  onBeforeRouteUpdate(exit)
  watch(note, schedule)
  onBeforeUnmount(() => {
    stop?.()
    disposed = true
    window.removeEventListener('pagehide', exit)
    window.removeEventListener('online', exit)
    window.removeEventListener('keydown', shortcut)
    void exit()
    ready.value = false
  })
  return { note, ready, saved, save, sync, undoable, redoable, initialize, reset, undo, redo, flush }
}
