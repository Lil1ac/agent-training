<template>
  <div
    ref="editRef"
    class="variable-chip-input"
    :class="{ 'is-disabled': disabled, 'variable-drop-target': canDrop }"
    @dragover="drag.over($event,canDrop)" @drop="dropField"
    :contenteditable="!disabled"
    :data-placeholder="placeholder"
    :style="boxStyle"
    @input="onInput"
    @keydown="onKeydown"
    @paste="onPaste"
    @mousedown="onMousedown"
    @blur="onBlur"
  />
</template>

<script setup lang="ts">
import { ref, watch, nextTick, onMounted, onUnmounted, computed } from 'vue'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'
import { useVariableDrag } from '../../composables/useVariableDrag'

const VAR_REG = /\{\{#([^#]+)#\}\}/g

function parseSegments(value: string): Array<{ type: 'text'; content: string } | { type: 'var'; raw: string; nodeId: string; varKey: string }> {
  if (!value) return []
  const segments: Array<{ type: 'text'; content: string } | { type: 'var'; raw: string; nodeId: string; varKey: string }> = []
  let lastEnd = 0
  let m: RegExpExecArray | null
  VAR_REG.lastIndex = 0
  while ((m = VAR_REG.exec(value)) !== null) {
    if (m.index > lastEnd) {
      segments.push({ type: 'text', content: value.slice(lastEnd, m.index) })
    }
    const inner = m[1].trim()
    const dot = inner.indexOf('.')
    const nodeId = dot >= 0 ? inner.slice(0, dot).trim() : inner
    const varKey = dot >= 0 ? inner.slice(dot + 1).trim() : ''
    segments.push({ type: 'var', raw: m[0], nodeId, varKey })
    lastEnd = m.index + m[0].length
  }
  if (lastEnd < value.length) {
    segments.push({ type: 'text', content: value.slice(lastEnd) })
  }
  return segments
}

function escapeForHtml(text: string): string {
  const div = document.createElement('div')
  div.textContent = text
  return div.innerHTML
}

const VAR_CHIP_ICON_SYS = '<span class="var-chip-icon var-chip-icon--sys" aria-hidden="true"><svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M8 4v1.5M8 10.5V12M5.5 8H4M12 8h-1.5M10.6 5.4l-1.06 1.06M6.46 9.54l-1.06 1.06M10.6 10.6l-1.06-1.06M6.46 6.46L5.4 5.4M14 8a6 6 0 11-12 0 6 6 0 0112 0z"/></svg></span>'
const VAR_CHIP_ICON_START = '<span class="var-chip-icon var-chip-icon--start" aria-hidden="true"><svg viewBox="0 0 16 16" fill="currentColor"><path d="M5 3l8 5-8 5V3z"/></svg></span>'
const VAR_CHIP_ICON_DEFAULT = '<span class="var-chip-icon var-chip-icon--default" aria-hidden="true"><svg viewBox="0 0 16 16" fill="currentColor"><path d="M6 4l4 4-4 4V4z"/></svg></span>'

function getVarLabelHtml(groups: VariableGroup[], nodeId: string, varKey: string): string {
  const g = groups.find(gr => gr.id === nodeId)
  const icon = nodeId === 'sys' ? VAR_CHIP_ICON_SYS : nodeId === 'start' ? VAR_CHIP_ICON_START : VAR_CHIP_ICON_DEFAULT
  if (!g) return `${icon} ${escapeForHtml(nodeId + '.' + varKey)}`
  const opt = g.options.find(o => o.value === varKey)
  const varLabel = opt ? opt.label : varKey
  return `${icon} ${escapeForHtml(g.label)} / ${escapeForHtml(varLabel)}`
}

const props = withDefaults(
  defineProps<{
    modelValue: string
    variableGroups: VariableGroup[]
    placeholder?: string
    disabled?: boolean
    rows?: number
  }>(),
  { placeholder: '', disabled: false, rows: 4 }
)

const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>()

const editRef = ref<HTMLDivElement | null>(null)
const lastEmitted = ref('')
const lineHeight = 22
const padding = 10

const savedSelection = ref<{ start: number; end: number } | null>(null)

function buildContent() {
  const el = editRef.value
  if (!el) return
  const segs = parseSegments(props.modelValue)
  el.textContent = ''
  segs.forEach(seg => {
    if (seg.type === 'text') {
      el.appendChild(document.createTextNode(seg.content))
    } else {
      const span = document.createElement('span')
      span.className = 'var-chip'
      span.contentEditable = 'false'
      span.dataset.var = seg.raw
      span.innerHTML = getVarLabelHtml(props.variableGroups, seg.nodeId, seg.varKey)
      el.appendChild(span)
    }
  })
  lastEmitted.value = props.modelValue
}

function serialize(el: HTMLDivElement): string {
  let s = ''
  const walk = (node: Node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      s += node.textContent || ''
      return
    }
    if (node.nodeType === Node.ELEMENT_NODE) {
      const elem = node as HTMLElement
      if (elem.classList.contains('var-chip') && elem.dataset.var) {
        s += elem.dataset.var
        return
      }
    }
    node.childNodes.forEach(walk)
  }
  el.childNodes.forEach(walk)
  return s
}

function nodeLength(n: Node): number {
  if (n.nodeType === Node.TEXT_NODE) return (n.textContent || '').length
  const el = n as HTMLElement
  if (el.classList?.contains('var-chip') && el.dataset?.var) return el.dataset.var.length
  let len = 0
  n.childNodes.forEach((c) => { len += nodeLength(c) })
  return len
}

/** 计算 DOM 中指定 container+offset 对应的序列化字符偏移 */
function getOffsetAt(root: HTMLDivElement, container: Node, containerOffset: number): number {
  let current = 0
  const walk = (node: Node): boolean => {
    if (node.nodeType === Node.ELEMENT_NODE && (node as HTMLElement).classList?.contains('var-chip')) {
      if (node === container || node.contains(container)) {
        return true
      }
      current += ((node as HTMLElement).dataset?.var || '').length
      return false
    }
    if (node === container) {
      if (node.nodeType === Node.TEXT_NODE) {
        current += containerOffset
      } else {
        for (let i = 0; i < containerOffset; i++) {
          current += nodeLength(node.childNodes[i])
        }
      }
      return true
    }
    if (node.nodeType === Node.TEXT_NODE) {
      current += (node.textContent || '').length
      return false
    }
    for (let i = 0; i < node.childNodes.length; i++) {
      if (walk(node.childNodes[i])) return true
    }
    return false
  }
  walk(root)
  return current
}

/** 获取当前选区对应的序列化字符偏移范围 */
function getSelectionCharOffsets(el: HTMLDivElement): { start: number; end: number } | null {
  const sel = window.getSelection()
  if (!sel || sel.rangeCount === 0) return null
  const range = sel.getRangeAt(0)
  if (!el.contains(range.commonAncestorContainer)) return null
  const start = getOffsetAt(el, range.startContainer, range.startOffset)
  const end = sel.isCollapsed ? start : getOffsetAt(el, range.endContainer, range.endOffset)
  return { start, end }
}

/** 将光标设置到 contenteditable 内指定字符偏移处 */
function setCaretToCharacterOffset(el: HTMLDivElement, targetOffset: number): boolean {
  const sel = window.getSelection()
  if (!sel) return false
  let current = 0
  let found: { node: Node; offset: number } | null = null
  const walk = (node: Node): boolean => {
    if (node.nodeType === Node.TEXT_NODE) {
      const len = (node.textContent || '').length
      if (current + len >= targetOffset) {
        found = { node, offset: targetOffset - current }
        return true
      }
      current += len
      return false
    }
    if (node.nodeType === Node.ELEMENT_NODE) {
      const elem = node as HTMLElement
      if (elem.classList.contains('var-chip') && elem.dataset.var) {
        const len = elem.dataset.var.length
        if (current + len >= targetOffset) {
          found = { node: elem, offset: targetOffset - current <= 0 ? 0 : 1 }
          return true
        }
        current += len
        return false
      }
    }
    for (let i = 0; i < node.childNodes.length; i++) {
      if (walk(node.childNodes[i])) return true
    }
    return false
  }
  walk(el)
  if (!found) {
    found = { node: el, offset: el.childNodes.length }
  }
  try {
    const range = document.createRange()
    if (found.node.nodeType === Node.TEXT_NODE) {
      range.setStart(found.node, Math.min(found.offset, (found.node.textContent || '').length))
      range.collapse(true)
    } else {
      const el = found.node as HTMLElement
      if (el.classList?.contains('var-chip')) {
        if (found.offset <= 0) range.setStartBefore(el)
        else range.setStartAfter(el)
        range.collapse(true)
      } else {
        range.setStart(found.node, Math.min(found.offset, found.node.childNodes.length))
        range.collapse(true)
      }
    }
    sel.removeAllRanges()
    sel.addRange(range)
    return true
  } catch {
    return false
  }
}

function onInput() {
  const el = editRef.value
  if (!el) return
  const value = serialize(el)
  lastEmitted.value = value
  emit('update:modelValue', value)
}

function findChipBeforeCursor(sel: Selection): HTMLElement | null {
  const node = sel.anchorNode
  if (!node) return null
  // 光标在父级 div 上（如 setStartAfter 产生的选区）
  if (node === editRef.value) {
    const idx = sel.anchorOffset
    if (idx <= 0) return null
    const prev = node.childNodes[idx - 1] as HTMLElement
    return prev?.classList?.contains('var-chip') ? prev : null
  }
  // 光标在文本节点内：仅当位于文本最开头（offset=0）时，前面的 chip 才算"紧邻"
  if (node.nodeType === Node.TEXT_NODE && sel.anchorOffset === 0) {
    const prev = node.previousSibling as HTMLElement | null
    if (prev?.classList?.contains('var-chip')) return prev
  }
  return null
}

function findChipAfterCursor(sel: Selection): HTMLElement | null {
  const node = sel.anchorNode
  if (!node) return null
  // 光标在父级 div 上
  if (node === editRef.value) {
    const idx = sel.anchorOffset
    if (idx >= node.childNodes.length) return null
    const next = node.childNodes[idx] as HTMLElement
    return next?.classList?.contains('var-chip') ? next : null
  }
  // 光标在文本节点内：仅当位于文本最末尾时，后面的 chip 才算"紧邻"
  if (node.nodeType === Node.TEXT_NODE && sel.anchorOffset === (node.textContent?.length ?? 0)) {
    const next = node.nextSibling as HTMLElement | null
    if (next?.classList?.contains('var-chip')) return next
  }
  return null
}

function onKeydown(e: KeyboardEvent) {
  const el = editRef.value
  if (!el) return
  const sel = window.getSelection()
  if (!sel || sel.rangeCount === 0) return

  if (e.key === 'Backspace' || e.key === 'Delete') {
    const range = sel.getRangeAt(0)
    const hasSelection = !sel.isCollapsed

    if (hasSelection && el.contains(range.commonAncestorContainer)) {
      e.preventDefault()
      // 保存光标序列化偏移，DOM 操作后恢复，避免删除后光标跳回开头
      const savedOffsets = getSelectionCharOffsets(el)
      // 先移除选区内的所有芯片（contentEditable=false 元素 deleteContents 行为不一致）
      el.querySelectorAll('.var-chip').forEach((c) => {
        if (sel.containsNode(c, true)) (c as HTMLElement).remove()
      })
      range.deleteContents()
      onInput()
      nextTick(() => {
        buildContent()
        if (savedOffsets) {
          setCaretToCharacterOffset(el, savedOffsets.start)
        }
        el.focus()
      })
      return
    }

    if (sel.isCollapsed && e.key === 'Backspace') {
      const chip = findChipBeforeCursor(sel)
      if (chip) {
        e.preventDefault()
        const savedOffsets = getSelectionCharOffsets(el)
        const varLen = (chip.dataset.var || '').length
        chip.remove()
        onInput()
        nextTick(() => {
          buildContent()
          if (savedOffsets) {
            setCaretToCharacterOffset(el, Math.max(0, savedOffsets.start - varLen))
          }
          el.focus()
        })
      }
    } else if (sel.isCollapsed && e.key === 'Delete') {
      const chip = findChipAfterCursor(sel)
      if (chip) {
        e.preventDefault()
        const savedOffsets = getSelectionCharOffsets(el)
        chip.remove()
        onInput()
        nextTick(() => {
          buildContent()
          if (savedOffsets) {
            setCaretToCharacterOffset(el, savedOffsets.start)
          }
          el.focus()
        })
      }
    }
  }
}

function getSelectedChip(): HTMLElement | null {
  const sel = window.getSelection()
  if (!sel || sel.rangeCount === 0 || !editRef.value) return null
  const range = sel.getRangeAt(0)
  const container = range.commonAncestorContainer
  const chip =
    container.nodeType === Node.ELEMENT_NODE && (container as HTMLElement).classList?.contains('var-chip')
      ? (container as HTMLElement)
      : (container as HTMLElement).closest?.('.var-chip') ?? null
  if (chip && editRef.value.contains(chip)) return chip as HTMLElement
  return null
}

function updateSelectedChipStyle() {
  const el = editRef.value
  if (!el) return
  const chip = getSelectedChip()
  el.querySelectorAll('.var-chip.is-selected').forEach(n => (n as HTMLElement).classList.remove('is-selected'))
  if (chip) chip.classList.add('is-selected')
}

function onMousedown(e: MouseEvent) {
  const target = (e.target as HTMLElement).closest?.('.var-chip') as HTMLElement | null
  if (target && editRef.value?.contains(target)) {
    e.preventDefault()
    const sel = window.getSelection()
    if (sel) {
      const range = document.createRange()
      range.selectNodeContents(target)
      sel.removeAllRanges()
      sel.addRange(range)
    }
    editRef.value?.focus()
    nextTick(updateSelectedChipStyle)
  }
}

function onBlur() {
  const el = editRef.value
  if (!el) return
  const offsets = getSelectionCharOffsets(el)
  if (offsets) savedSelection.value = offsets
}

function onPaste(e: ClipboardEvent) {
  e.preventDefault()
  const text = e.clipboardData?.getData('text/plain') ?? ''
  document.execCommand('insertText', false, text)
}

function syncFromValue() {
  if (props.modelValue === lastEmitted.value) return
  buildContent()
}

/**
 * 在当前光标位置插入文本。
 * 策略：直接操作序列化字符串（在光标偏移处拼接），然后重建 DOM 并恢复光标。
 * 这样无论输入框是否拥有焦点都能正确插入。
 */
function insertAtCursor(text: string) {
  const el = editRef.value
  if (!el) return

  let start: number
  let end: number

  const sel = window.getSelection()
  const inInput = sel && sel.rangeCount > 0 && el.contains(sel.getRangeAt(0).commonAncestorContainer)

  if (inInput) {
    const offsets = getSelectionCharOffsets(el)
    if (offsets) {
      start = offsets.start
      end = offsets.end
    } else {
      start = end = (lastEmitted.value || '').length
    }
  } else if (savedSelection.value) {
    start = savedSelection.value.start
    end = savedSelection.value.end
  } else {
    start = end = (lastEmitted.value || '').length
  }

  const currentValue = lastEmitted.value || ''
  const newValue = currentValue.slice(0, start) + text + currentValue.slice(end)
  const newCursorPos = start + text.length

  lastEmitted.value = newValue
  emit('update:modelValue', newValue)

  savedSelection.value = { start: newCursorPos, end: newCursorPos }

  nextTick(() => {
    buildContent()
    nextTick(() => {
      el.focus()
      setCaretToCharacterOffset(el, newCursorPos)
    })
  })
}

const drag=useVariableDrag()
const canDrop=computed(() => !props.disabled && !!drag.match(props.variableGroups || []))
function dropField(e:DragEvent) {
  const item=drag.take(e, props.disabled ? [] : props.variableGroups || [])
  if (item) insertAtCursor('{{#'+item.node+'.'+item.key+'#}}')
}

defineExpose({ insertAtCursor })

const boxStyle = computed(() => {
  const h = props.rows * lineHeight + padding * 2
  return { minHeight: `${h}px`, maxHeight: `${h}px` }
})

function onSelectionChange() {
  if (!editRef.value) return
  updateSelectedChipStyle()
}

onMounted(() => {
  buildContent()
  document.addEventListener('selectionchange', onSelectionChange)
})

onUnmounted(() => {
  document.removeEventListener('selectionchange', onSelectionChange)
})

watch(() => props.modelValue, syncFromValue)
watch(() => props.variableGroups, () => nextTick(syncFromValue), { deep: true })
</script>

<style scoped>
.variable-chip-input {
  display: block;
  width: 100%;
  min-width: 0;
  max-width: 100%;
  padding: 8px 12px;
  box-sizing: border-box;
  border: 1px solid var(--el-border-color);
  border-radius: var(--el-border-radius-base);
  background: var(--el-fill-color-blank);
  font-size: 14px;
  line-height: 22px;
  color: var(--el-text-color-primary);
  outline: none;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
}
.variable-chip-input:empty::before,
.variable-chip-input[data-placeholder]:empty::before {
  content: attr(data-placeholder);
  color: var(--el-text-color-placeholder);
}
.variable-chip-input.is-disabled {
  background: var(--el-fill-color-light);
  color: var(--el-text-color-placeholder);
  cursor: not-allowed;
}
.variable-chip-input:focus {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 1px var(--el-color-primary);
}

/* 变量芯片内图标：与文字对齐 */
.variable-chip-input :deep(.var-chip .var-chip-icon) {
  display: inline-flex;
  align-items: center;
  vertical-align: middle;
  width: 12px;
  height: 12px;
  margin-right: 4px;
}
.variable-chip-input :deep(.var-chip .var-chip-icon svg) {
  width: 100%;
  height: 100%;
}

/* 变量芯片，圆角、灰底、无 x */
.variable-chip-input :deep(.var-chip) {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  margin: 0 2px;
  border-radius: 6px;
  background: var(--el-fill-color);
  color: var(--el-text-color-regular);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  user-select: none;
  vertical-align: baseline;
  outline: none;
  transition: box-shadow 0.15s ease;
}
/* 变量芯片选中态：选中框 */
.variable-chip-input :deep(.var-chip.is-selected) {
  box-shadow: 0 0 0 2px var(--el-color-primary);
}
</style>
