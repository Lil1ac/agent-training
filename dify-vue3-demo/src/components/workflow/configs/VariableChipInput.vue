<template>
  <div
    ref="editRef"
    class="variable-chip-input"
    :class="{ 'is-disabled': disabled }"
    :contenteditable="!disabled"
    :data-placeholder="placeholder"
    :style="boxStyle"
    @input="onInput"
    @keydown="onKeydown"
    @paste="onPaste"
    @mousedown="onMousedown"
  />
</template>

<script setup lang="ts">
import { ref, watch, nextTick, onMounted, onUnmounted, computed } from 'vue'
import type { VariableGroup } from '../composables/usePromptVariableGroups'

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

function getVarLabel(groups: VariableGroup[], nodeId: string, varKey: string): string {
  const g = groups.find(gr => gr.id === nodeId)
  if (!g) return `${nodeId}.${varKey}`
  const opt = g.options.find(o => o.value === varKey)
  const varLabel = opt ? opt.label : varKey
  const icon = nodeId === 'sys' ? '⚙' : nodeId === 'start' ? '🏠' : '▸'
  return `${icon} ${g.label} / ${varLabel}`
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
      span.textContent = getVarLabel(props.variableGroups, seg.nodeId, seg.varKey)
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
  if (node === editRef.value) {
    const idx = sel.anchorOffset
    if (idx <= 0) return null
    const prev = node.childNodes[idx - 1] as HTMLElement
    return prev?.classList?.contains('var-chip') ? prev : null
  }
  const prev = node.previousSibling as HTMLElement
  if (prev?.classList?.contains('var-chip')) return prev
  if (node.nodeType === Node.TEXT_NODE && sel.anchorOffset === 0 && node.previousSibling) {
    const p = node.previousSibling as HTMLElement
    return p.classList?.contains('var-chip') ? p : null
  }
  return null
}

function findChipAfterCursor(sel: Selection): HTMLElement | null {
  const node = sel.anchorNode
  if (!node) return null
  if (node === editRef.value) {
    const idx = sel.anchorOffset
    if (idx >= node.childNodes.length) return null
    const next = node.childNodes[idx] as HTMLElement
    return next?.classList?.contains('var-chip') ? next : null
  }
  const next = node.nextSibling as HTMLElement
  if (next?.classList?.contains('var-chip')) return next
  if (node.nodeType === Node.TEXT_NODE && sel.anchorOffset === (node.textContent?.length ?? 0) && node.nextSibling) {
    const n = node.nextSibling as HTMLElement
    return n.classList?.contains('var-chip') ? n : null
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
      const chip = getSelectedChip()
      if (chip) {
        chip.remove()
      } else {
        range.deleteContents()
      }
      onInput()
      nextTick(() => el.focus())
      return
    }

    if (sel.isCollapsed && e.key === 'Backspace') {
      const chip = findChipBeforeCursor(sel)
      if (chip) {
        e.preventDefault()
        chip.remove()
        onInput()
        nextTick(() => el.focus())
      }
    } else if (sel.isCollapsed && e.key === 'Delete') {
      const chip = findChipAfterCursor(sel)
      if (chip) {
        e.preventDefault()
        chip.remove()
        onInput()
        nextTick(() => el.focus())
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

function onPaste(e: ClipboardEvent) {
  e.preventDefault()
  const text = e.clipboardData?.getData('text/plain') ?? ''
  document.execCommand('insertText', false, text)
}

function syncFromValue() {
  if (props.modelValue === lastEmitted.value) return
  buildContent()
}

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

/* Dify 风格变量芯片：圆角、灰底、无 x */
.variable-chip-input :deep(.var-chip) {
  display: inline;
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
