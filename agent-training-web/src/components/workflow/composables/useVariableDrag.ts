import { computed, inject, provide, ref, shallowRef, type InjectionKey, type Ref } from 'vue'
import type { VariableGroup, VariableOption } from './usePromptVariableGroups'

type DragField = { node: string; key: string; type: string }
const mime = 'application/x-training-variable'
const scopeKey: InjectionKey<{
  fields: Ref<VariableGroup[]>
  current: Ref<DragField | undefined>
  enabled: Readonly<Ref<boolean>>
}> = Symbol('workflow.variable')

// 同一编辑器内共享字段标识，拖动时不向浏览器传递任何运行数据。
export function provideVariableDrag(enabled: Readonly<Ref<boolean>>) {
  provide(scopeKey, { enabled, fields: shallowRef([]), current: ref() })
}
export function useVariableDrag() {
  const scope = inject(scopeKey, null)
  const active = computed(() => (scope?.enabled.value ? scope.current.value : undefined))
  function start(event: DragEvent, node: string, field: VariableOption) {
    if (!scope?.enabled.value || !event.dataTransfer) return
    scope.current.value = { node, key: field.value, type: field.type }
    event.dataTransfer.setData(mime, node + '.' + field.value)
    event.dataTransfer.effectAllowed = 'copy'
  }
  function end() {
    if (scope) scope.current.value = undefined
  }
  // 源节点可能被删除或改过输出类型，落下时重新按目标的上游范围和类型检查。
  function match(groups: VariableGroup[]) {
    const item = active.value
    if (!item) return
    const opt = groups
      .find((g) => g.id === item.node)
      ?.options.find((o) => o.value === item.key && o.type === item.type)
    if (opt) return item
  }
  function over(e: DragEvent, valid: boolean) {
    if (!active.value) return
    e.preventDefault()
    e.stopPropagation()
    if (e.dataTransfer) e.dataTransfer.dropEffect = valid ? 'copy' : 'none'
  }
  function take(e: DragEvent, groups: VariableGroup[]) {
    if (!active.value) return
    e.preventDefault()
    e.stopPropagation()
    const item = match(groups)
    end()
    if (item && e.dataTransfer?.getData(mime) === item.node + '.' + item.key) return item
  }
  return { scope, start, end, match, over, take }
}
