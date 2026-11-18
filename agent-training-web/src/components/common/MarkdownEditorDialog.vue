<template>
  <el-dialog
    class="markdown-editor-dialog"
    :model-value="modelValue"
    :title="title"
    width="min(1200px, 94vw)"
    top="3vh"
    destroy-on-close
    :close-on-click-modal="false"
    :before-close="beforeClose"
    @open="onOpen"
  >
    <div class="md-editor">
      <!-- 工具栏 -->
      <div class="md-editor__toolbar" aria-label="Markdown 编辑工具栏">
        <div class="md-toolbar-group">
          <el-tooltip content="标题 (## )" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('## ', '', '小节标题')" title="标题">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 12h12"/><path d="M6 4v16"/><path d="M18 4v1"/><path d="M14 4v16"/><path d="M18 8v1"/><path d="M22 8v1"/><path d="M18 20v1"/><path d="M22 20v1"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="加粗 (**text**)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('**', '**', '重点内容')" title="加粗">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M6 4h8a4 4 0 0 1 4 4 4 4 0 0 1-4 4H6z"/><path d="M6 12h9a4 4 0 0 1 4 4 4 4 0 0 1-4 4H6z"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="斜体 (*text*)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('*', '*', '强调文字')" title="斜体">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><line x1="19" y1="4" x2="10" y2="4"/><line x1="14" y1="20" x2="5" y2="20"/><line x1="15" y1="4" x2="9" y2="20"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="删除线 (~~text~~)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('~~', '~~', '删除文字')" title="删除线">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M17.3 4.9A3 3 0 0 0 14 4H9.5A3.5 3.5 0 0 0 8 10.8V12"/><path d="M6.7 19.1A3 3 0 0 0 10 20h4.5a3.5 3.5 0 0 0 1.5-6.8V12"/><line x1="4" y1="12" x2="20" y2="12"/></svg>
            </button>
          </el-tooltip>
        </div>
        <span class="md-toolbar-divider" />
        <div class="md-toolbar-group">
          <el-tooltip content="无序列表 (- )" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('- ', '', '列表项')" title="无序列表">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="8" y1="6" x2="21" y2="6"/><line x1="8" y1="12" x2="21" y2="12"/><line x1="8" y1="18" x2="21" y2="18"/><line x1="3" y1="6" x2="3.01" y2="6"/><line x1="3" y1="12" x2="3.01" y2="12"/><line x1="3" y1="18" x2="3.01" y2="18"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="有序列表 (1. )" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('1. ', '', '列表项')" title="有序列表">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="10" y1="6" x2="21" y2="6"/><line x1="10" y1="12" x2="21" y2="12"/><line x1="10" y1="18" x2="21" y2="18"/><path d="M4 6h1v4"/><path d="M4 10h2"/><path d="M6 18H4c0-1 2-2 2-3s-1-1.5-2-1"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="引用 (> )" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('> ', '', '引用文字')" title="引用">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 21c3 0 7-1 7-8V5c0-1.25-.756-2.017-2-2H4c-1.25 0-2 .75-2 1.972V11c0 1.25.75 2 2 2 1 0 1 0 1 1v1c0 1-1 2-2 2s-1 .008-1 1.031V20c0 1 0 1 1 1z"/><path d="M15 21c3 0 7-1 7-8V5c0-1.25-.757-2.017-2-2h-4c-1.25 0-2 .75-2 1.972V11c0 1.25.75 2 2 2h.75c0 2.25.25 4-2.75 4v3c0 1 0 1 1 1z"/></svg>
            </button>
          </el-tooltip>
        </div>
        <span class="md-toolbar-divider" />
        <div class="md-toolbar-group">
          <el-tooltip content="链接 ([text](url))" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('[', '](https://)', '链接文字')" title="链接">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="图片 (![alt](url))" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('![', '](https://)', '图片描述')" title="图片">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>
            </button>
          </el-tooltip>
        </div>
        <span class="md-toolbar-divider" />
        <div class="md-toolbar-group">
          <el-tooltip content="代码块 (```)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('```text\n', '\n```', '代码或示例')" title="代码块">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="行内代码 (`code`)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('`', '`', '代码')" title="行内代码">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="8 4 4 12 8 20"/><line x1="17" y1="3" x2="13" y2="21"/><polyline points="16 4 20 12 16 20"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="表格" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('\n| 列1 | 列2 | 列3 |\n| --- | --- | --- |\n| ', ' | ', '内容')" title="表格">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"/><line x1="3" y1="9" x2="21" y2="9"/><line x1="3" y1="15" x2="21" y2="15"/><line x1="9" y1="3" x2="9" y2="21"/><line x1="15" y1="3" x2="15" y2="21"/></svg>
            </button>
          </el-tooltip>
          <el-tooltip content="分割线 (---)" placement="bottom" :show-after="500">
            <button class="md-tool-btn" @click="insertMarkdown('\n---\n', '', '')" title="分割线">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="4" y1="12" x2="20" y2="12"/></svg>
            </button>
          </el-tooltip>
        </div>
        <div class="md-toolbar-spacer" />
        <el-segmented v-model="mode" :options="modeOptions" size="small" class="md-mode-switch" />
      </div>

      <!-- 编辑 / 预览区域 -->
      <div class="md-editor__body" :class="`is-${mode}`">
        <div v-show="mode !== 'preview'" class="md-pane md-pane--edit">
          <div class="md-pane__head">
            <span class="md-pane__label">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>
              Markdown 编辑
            </span>
            <span class="md-pane__count" :class="{ 'is-over': localContent.length > 5000 }">{{ localContent.length }} 字</span>
          </div>
          <Codemirror
            v-model="localContent"
            class="md-editor__code"
            placeholder="输入任务描述，支持标题、列表、代码块、链接、表格等 Markdown 语法"
            :extensions="editorExtensions"
            :indent-with-tab="false"
            :tab-size="2"
            @ready="onEditorReady"
          />
        </div>

        <div v-show="mode !== 'edit'" class="md-pane md-pane--preview">
          <div class="md-pane__head">
            <span class="md-pane__label">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
              预览
            </span>
            <span class="md-pane__badge">学生端展示效果</span>
          </div>
          <div class="md-preview-wrap">
            <div v-if="previewHtml" class="md-preview markdown-body" v-html="previewHtml" />
            <div v-else class="md-preview-empty">
              <div class="md-preview-empty__icon">
                <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/><polyline points="10 9 9 9 8 9"/></svg>
              </div>
              <p class="md-preview-empty__title">暂无内容</p>
              <p class="md-preview-empty__desc">在左侧编辑区输入 Markdown 内容，这里将实时展示学生端看到的效果</p>
            </div>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="md-dialog-footer">
        <span class="md-footer-hint">
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>
          支持 Markdown 语法，学生端将自动渲染为富文本展示
        </span>
        <div class="md-footer-actions">
          <el-button @click="requestClose">取消</el-button>
          <el-button type="primary" @click="confirmSave">保存描述</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, shallowRef, watch } from 'vue'
import { Codemirror, type Events as CodemirrorEvents } from 'vue-codemirror'
import { EditorView } from '@codemirror/view'
import { ElMessageBox } from 'element-plus'
import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(defineProps<{
  modelValue: boolean
  content: string
  title?: string
}>(), {
  title: 'Markdown 编辑器'
})

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'save', value: string): void
}>()

const localContent = ref('')
const initialContent = ref('')
const mode = ref<'split' | 'edit' | 'preview'>('split')
// 使用编辑器组件实际发出的实例类型，并保持 CodeMirror 实例的身份。
type EditorReadyPayload = Parameters<CodemirrorEvents['ready']>[0]
const editorView = shallowRef<EditorReadyPayload['view'] | null>(null)

const modeOptions = [
  { label: '分屏', value: 'split' },
  { label: '编辑', value: 'edit' },
  { label: '预览', value: 'preview' }
]

const editorExtensions = [EditorView.lineWrapping]
const previewHtml = computed(() => renderMarkdown(localContent.value))
const hasChanged = computed(() => localContent.value !== initialContent.value)

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) resetDraft()
  }
)

function resetDraft() {
  localContent.value = props.content || ''
  initialContent.value = props.content || ''
  mode.value = 'split'
}

function onOpen() {
  resetDraft()
  nextTick(() => editorView.value?.focus())
}

function onEditorReady(payload: EditorReadyPayload) {
  editorView.value = payload.view
}

function insertMarkdown(prefix: string, suffix = '', placeholder = '') {
  const view = editorView.value
  if (!view) {
    localContent.value += `${prefix}${placeholder}${suffix}`
    return
  }

  const selection = view.state.selection.main
  const selectedText = view.state.doc.sliceString(selection.from, selection.to)
  const body = selectedText || placeholder
  const inserted = `${prefix}${body}${suffix}`
  const cursor = selection.from + prefix.length + body.length

  view.dispatch({
    changes: { from: selection.from, to: selection.to, insert: inserted },
    selection: { anchor: selectedText ? selection.from + inserted.length : cursor }
  })
  view.focus()
}

async function confirmClose() {
  if (hasChanged.value) {
    try {
      await ElMessageBox.confirm('当前 Markdown 内容尚未保存，确定关闭编辑器？', '关闭编辑器', {
        confirmButtonText: '关闭',
        cancelButtonText: '继续编辑',
        type: 'warning'
      })
    } catch {
      return false
    }
  }
  return true
}

async function requestClose() {
  if (!(await confirmClose())) return
  emit('update:modelValue', false)
}

async function beforeClose(done: () => void) {
  if (!(await confirmClose())) return
  done()
  emit('update:modelValue', false)
}

function confirmSave() {
  emit('save', localContent.value)
  initialContent.value = localContent.value
  emit('update:modelValue', false)
}
</script>

<style scoped>
/* 阻止弹窗 body 撑开，强制内部滚动 */
.markdown-editor-dialog :deep(.el-dialog__body) {
  overflow: hidden;
  padding: 16px 20px;
}

/* ===== 编辑器整体 ===== */
.md-editor {
  display: flex;
  flex-direction: column;
  height: 80vh;
  min-height: 60vh;
  max-height: calc(100dvh - 180px);
  border: 1px solid var(--card-border);
  border-radius: 12px;
  overflow: hidden;
  background: var(--card-bg);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

/* ===== 工具栏 ===== */
.md-editor__toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--card-border);
  background: #fafbfc;
}

.md-toolbar-group {
  display: flex;
  align-items: center;
  gap: 2px;
}

.md-toolbar-divider {
  width: 1px;
  height: 22px;
  background: var(--card-border);
  margin: 0 4px;
  flex-shrink: 0;
}

.md-tool-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #475569;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
  flex-shrink: 0;
}

.md-tool-btn:hover {
  background: #e8ecf1;
  color: #0f172a;
}

.md-tool-btn:active {
  background: #dde2e8;
}

.md-tool-btn:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 1px;
}

.md-toolbar-spacer {
  flex: 1;
}

.md-mode-switch {
  flex-shrink: 0;
}

/* ===== 编辑/预览主体 ===== */
.md-editor__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: grid;
  grid-template-columns: 1fr 1fr;
}

.md-editor__body.is-edit,
.md-editor__body.is-preview {
  grid-template-columns: 1fr;
}

/* ===== 面板通用 ===== */
.md-pane {
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.md-pane--edit {
  border-right: 1px solid var(--card-border);
}

.md-editor__body.is-edit .md-pane--edit {
  border-right: 0;
}

.md-pane__head {
  height: 38px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 14px;
  border-bottom: 1px solid var(--card-border);
  background: #fafbfc;
  flex-shrink: 0;
}

.md-pane__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: #475569;
  letter-spacing: 0.01em;
}

.md-pane__label svg {
  color: #94a3b8;
  flex-shrink: 0;
}

.md-pane__count {
  font-size: 11.5px;
  color: #94a3b8;
  font-variant-numeric: tabular-nums;
  transition: color 0.2s ease;
}

.md-pane__count.is-over {
  color: #ef4444;
  font-weight: 600;
}

.md-pane__badge {
  font-size: 11px;
  color: #64748b;
  background: #f1f5f9;
  padding: 2px 8px;
  border-radius: 10px;
  border: 1px solid #e2e8f0;
}

/* ===== 代码编辑器 ===== */
.md-editor__code {
  flex: 1;
  min-height: 0;
}

.md-editor__code :deep(.cm-editor) {
  height: 100%;
  font-size: 14px;
  color: var(--el-text-color-primary);
  background: var(--card-bg);
}

.md-editor__code :deep(.cm-scroller) {
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
  line-height: 1.75;
  padding: 4px 0;
}

.md-editor__code :deep(.cm-content) {
  padding: 12px 16px;
}

.md-editor__code :deep(.cm-line) {
  padding: 0;
}

.md-editor__code :deep(.cm-placeholder) {
  color: #94a3b8;
  font-style: italic;
}

.md-editor__code :deep(.cm-cursor) {
  border-left-color: var(--el-color-primary);
}

.md-editor__code :deep(.cm-focused .cm-selectionBackground),
.md-editor__code :deep(.cm-selectionBackground) {
  background: rgba(0, 181, 120, 0.15) !important;
}

.md-editor__code :deep(.cm-activeLine) {
  background: rgba(0, 181, 120, 0.04);
}

/* ===== 预览区 ===== */
.md-preview-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.md-preview {
  padding: 24px 28px;
  color: var(--el-text-color-primary);
  background: var(--card-bg);
}

/* ===== 空预览 ===== */
.md-preview-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  min-height: 320px;
  padding: 40px 20px;
  text-align: center;
  background: #fafbfc;
}

.md-preview-empty__icon {
  color: #cbd5e1;
  margin-bottom: 16px;
}

.md-preview-empty__title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
  color: #64748b;
}

.md-preview-empty__desc {
  margin: 0;
  font-size: 13px;
  color: #94a3b8;
  max-width: 280px;
  line-height: 1.6;
}

/* ===== Markdown 预览排版 (GitHub-like) ===== */
.md-preview :deep(h1) {
  font-size: 1.75em;
  font-weight: 700;
  margin: 0 0 16px;
  padding-bottom: 8px;
  border-bottom: 1px solid #e2e8f0;
  color: #0f172a;
  letter-spacing: -0.02em;
}

.md-preview :deep(h2) {
  font-size: 1.35em;
  font-weight: 600;
  margin: 24px 0 12px;
  padding-bottom: 6px;
  border-bottom: 1px solid #f1f5f9;
  color: #1e293b;
  letter-spacing: -0.01em;
}

.md-preview :deep(h3) {
  font-size: 1.15em;
  font-weight: 600;
  margin: 20px 0 8px;
  color: #334155;
}

.md-preview :deep(h4) {
  font-size: 1.05em;
  font-weight: 600;
  margin: 16px 0 8px;
  color: #475569;
}

.md-preview :deep(p) {
  margin: 0 0 12px;
  line-height: 1.7;
  color: #334155;
}

.md-preview :deep(p:last-child) {
  margin-bottom: 0;
}

.md-preview :deep(ul),
.md-preview :deep(ol) {
  margin: 0 0 12px;
  padding-left: 1.6em;
  line-height: 1.7;
  color: #334155;
}

.md-preview :deep(li) {
  margin-bottom: 4px;
}

.md-preview :deep(li > p) {
  margin-bottom: 4px;
}

.md-preview :deep(strong) {
  font-weight: 600;
  color: #0f172a;
}

.md-preview :deep(em) {
  font-style: italic;
}

.md-preview :deep(blockquote) {
  margin: 0 0 16px;
  padding: 10px 16px;
  border-left: 4px solid var(--el-color-primary);
  background: rgba(0, 181, 120, 0.04);
  border-radius: 0 6px 6px 0;
  color: #475569;
}

.md-preview :deep(blockquote p) {
  margin: 0;
  color: inherit;
}

.md-preview :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
  font-size: 0.88em;
  padding: 2px 6px;
  border-radius: 4px;
  background: #f1f5f9;
  color: #e11d48;
  font-weight: 500;
}

.md-preview :deep(pre) {
  margin: 0 0 16px;
  padding: 16px;
  border-radius: 8px;
  background: #1e293b;
  overflow-x: auto;
  border: 1px solid #334155;
}

.md-preview :deep(pre code) {
  background: none;
  color: #e2e8f0;
  padding: 0;
  font-size: 0.85em;
  line-height: 1.65;
  font-weight: 400;
}

.md-preview :deep(a) {
  color: var(--el-color-primary);
  text-decoration: none;
  font-weight: 500;
}

.md-preview :deep(a:hover) {
  text-decoration: underline;
}

.md-preview :deep(hr) {
  margin: 24px 0;
  border: none;
  border-top: 1px solid #e2e8f0;
}

.md-preview :deep(table) {
  width: 100%;
  margin: 0 0 16px;
  border-collapse: collapse;
  font-size: 0.92em;
}

.md-preview :deep(th),
.md-preview :deep(td) {
  border: 1px solid #e2e8f0;
  padding: 10px 14px;
  text-align: left;
}

.md-preview :deep(th) {
  background: #f8fafc;
  font-weight: 600;
  color: #334155;
}

.md-preview :deep(tr:nth-child(even)) {
  background: #fafbfc;
}

.md-preview :deep(img) {
  max-width: 100%;
  border-radius: 6px;
}

/* ===== Dialog Footer ===== */
.md-dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.md-footer-hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: #94a3b8;
}

.md-footer-hint svg {
  flex-shrink: 0;
}

.md-footer-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

/* ===== 响应式 ===== */
@media (max-width: 900px) {
  .md-editor {
    height: 85vh;
    min-height: 60vh;
    max-height: calc(100dvh - 140px);
  }

  .md-editor__body {
    grid-template-columns: 1fr;
  }

  .md-pane--edit {
    border-right: 0;
    border-bottom: 1px solid var(--card-border);
  }

  .md-editor__body.is-split .md-pane {
    min-height: 38vh;
  }

  .md-dialog-footer {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}
</style>
