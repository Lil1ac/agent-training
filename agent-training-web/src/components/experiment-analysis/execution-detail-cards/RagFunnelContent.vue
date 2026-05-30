<template>
  <div class="rag-funnel" :class="[`rag-funnel--${variant}`]">
    <!-- 第一层：检索词 Query -->
    <div v-if="query" class="rag-funnel__layer rag-funnel__layer--query">
      <span class="rag-funnel__label">第一层 · 检索词 (Query)</span>
      <div v-if="queryThinkBlocks.length" class="rag-funnel__query-think">
        <div class="rag-funnel__query-think-title">思考链</div>
        <div
          v-for="(block, bi) in queryThinkBlocks"
          :key="bi"
          class="rag-funnel__query-think-body"
          v-html="renderMarkdown(block)"
        />
      </div>
      <div class="rag-funnel__query-box" v-html="renderMarkdown(displayQuery || '(空)')" />
      <p class="rag-funnel__hint">经过工作流 Prompt 模板转换后的真实查询，用于向量检索。</p>
    </div>
    <!-- 第二层：向量库匹配 Top-N -->
    <div v-if="chunks.length" class="rag-funnel__layer rag-funnel__layer--candidates">
      <span class="rag-funnel__label">第二层 · 向量库匹配 (Top-N 段落与相关度)</span>
      <div class="rag-funnel__chunks">
        <div
          v-for="(chunk, ci) in chunks"
          :key="ci"
          class="rag-funnel__chunk"
          :class="{ 'rag-funnel__chunk--selected': selectedChunkIndices.includes(ci) }"
        >
          <span v-if="chunk.score != null" class="rag-funnel__chunk-score">相关度 {{ formatRagScore(chunk.score) }}</span>
          <span v-if="selectedChunkIndices.includes(ci)" class="rag-funnel__chunk-selected">已入选 Prompt</span>
          <div class="rag-funnel__chunk-content">{{ chunk.content ?? chunk.text ?? '(无内容)' }}</div>
        </div>
      </div>
      <p class="rag-funnel__hint">高亮项表示最终被选入下游 LLM 的 Context，便于理解“为什么有的被召回但未进入回答”。</p>
    </div>
    <div v-else-if="resultText" class="rag-funnel__layer">
      <span class="rag-funnel__label">{{ resultText === '无检索结果' ? '检索结果' : '原始输出' }}</span>
      <pre v-if="resultText !== '无检索结果'" class="rag-funnel__pre">{{ resultText }}</pre>
      <p v-else class="rag-funnel__empty">{{ resultText }}</p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { formatRagScore } from '@/components/experiment-analysis/shared/ragStep'
import type { RagChunk } from '@/components/experiment-analysis/shared/ragStep'
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { extractAllThinkBlocks, stripThinkFromText } from '@/utils/traceOutput'

const props = withDefaults(
  defineProps<{
    query: string
    chunks: RagChunk[]
    selectedChunkIndices?: number[]
    resultText?: string
    variant?: 'card' | 'popover'
  }>(),
  { selectedChunkIndices: () => [], resultText: '', variant: 'card' }
)

const queryThinkBlocks = computed(() => extractAllThinkBlocks(props.query || ''))
const displayQuery = computed(() => stripThinkFromText(props.query || '').trim())
</script>

<style scoped>
.rag-funnel {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.rag-funnel--popover {
  gap: 12px;
}

.rag-funnel__layer {
  padding: 12px 0;
  border-bottom: 1px dashed var(--panel-border);
}

.rag-funnel__layer:last-child {
  border-bottom: none;
}

.rag-funnel--popover .rag-funnel__layer {
  padding: 8px 0;
}

.rag-funnel__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.rag-funnel--popover .rag-funnel__label {
  font-size: 10px;
  margin-bottom: 6px;
}

.rag-funnel__layer--query .rag-funnel__query-box {
  padding: 12px 14px;
  background: linear-gradient(135deg, var(--context-knowledge-bg) 0%, color-mix(in srgb, var(--context-knowledge-bg) 80%, var(--card-bg)) 100%);
  border-radius: 8px;
  border-left: 4px solid var(--panel-accent);
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  color: var(--text-color);
}

.rag-funnel__query-think {
  margin-bottom: 10px;
  border: 1px solid var(--think-border);
  background: var(--think-bg);
  border-radius: 6px;
  padding: 8px 10px;
}

.rag-funnel__query-think-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--panel-muted);
  margin-bottom: 6px;
  letter-spacing: 0.02em;
}

.rag-funnel__query-think-body {
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
}

.rag-funnel__query-think-body + .rag-funnel__query-think-body {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--think-border);
}

.rag-funnel--popover .rag-funnel__query-box {
  padding: 8px 10px;
  font-size: 12px;
}

.rag-funnel__query-box :deep(p) {
  margin: 0 0 0.5em;
}

.rag-funnel__query-box :deep(p:last-child) {
  margin-bottom: 0;
}

.rag-funnel__query-box :deep(pre),
.rag-funnel__query-box :deep(code),
.rag-funnel__query-think-body :deep(pre),
.rag-funnel__query-think-body :deep(code) {
  background: var(--el-fill-color-light);
  border-radius: 4px;
  padding: 2px 6px;
  font-size: 12px;
  font-family: ui-monospace, monospace;
}

.rag-funnel__hint {
  font-size: 11px;
  color: var(--panel-muted);
  margin: 8px 0 0;
  line-height: 1.4;
}

.rag-funnel--popover .rag-funnel__hint {
  font-size: 10px;
  margin: 4px 0 0;
}

.rag-funnel__layer--candidates .rag-funnel__chunks {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rag-funnel--popover .rag-funnel__chunks {
  gap: 6px;
}

.rag-funnel__chunk {
  position: relative;
  padding: 10px 12px;
  padding-top: 28px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  box-shadow: var(--card-shadow);
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.rag-funnel__chunk--selected {
  border-color: var(--el-color-success);
  background: linear-gradient(135deg, var(--status-success-bg) 0%, color-mix(in srgb, var(--status-success-bg) 60%, var(--card-bg)) 100%);
  box-shadow: 0 0 0 2px var(--status-success-border);
}

.rag-funnel--popover .rag-funnel__chunk {
  padding: 6px 10px;
  padding-top: 24px;
  border-radius: 6px;
}

.rag-funnel__chunk-score {
  position: absolute;
  top: 6px;
  right: 8px;
  font-size: 10px;
  font-weight: 600;
  color: var(--panel-accent);
  background: var(--panel-accent-light);
  padding: 2px 6px;
  border-radius: 4px;
}

.rag-funnel__chunk-selected {
  position: absolute;
  top: 6px;
  left: 8px;
  font-size: 10px;
  font-weight: 700;
  color: var(--status-success-color);
  background: var(--status-success-bg);
  padding: 2px 8px;
  border-radius: 4px;
}

.rag-funnel__chunk-content {
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--panel-text);
  font-size: 12px;
  line-height: 1.45;
  max-height: 120px;
  overflow-y: auto;
}

.rag-funnel--popover .rag-funnel__chunk-content {
  max-height: 80px;
  font-size: 11px;
}

.rag-funnel__pre {
  margin: 0;
  padding: 10px 12px;
  background: var(--panel-bg);
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 200px;
  overflow-y: auto;
  font-family: ui-monospace, monospace;
  color: var(--text-color);
}

.rag-funnel__empty {
  margin: 0;
  padding: 10px 12px;
  font-size: 13px;
  color: var(--panel-muted);
  background: var(--panel-bg);
  border-radius: 6px;
  border: 1px solid var(--card-border);
}

.rag-funnel--popover .rag-funnel__pre {
  padding: 8px 10px;
  max-height: 120px;
  font-size: 11px;
}
</style>
