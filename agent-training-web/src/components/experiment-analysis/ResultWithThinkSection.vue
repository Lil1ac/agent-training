<template>
  <div class="result-with-think">
    <div v-if="loading && !resultHtml" class="result-with-think__loading">
      <el-icon class="is-loading"><Loading /></el-icon>
      <span>{{ loadingLabel }}</span>
    </div>
    <template v-else>
      <slot name="before-result" />
      <section v-if="hasThink" class="result-with-think__think">
        <el-collapse class="result-with-think__collapse" :model-value="thinkCollapseActive">
          <el-collapse-item name="think">
            <template #title>
              <span class="result-with-think__think-title">
                <span class="result-with-think__think-icon" aria-hidden="true">🧠</span>
                思考链
                
              </span>
              <span class="result-with-think__think-hint">{{ thinkHint }}</span>
            </template>
            <div v-if="showLegend" class="result-with-think__legend">
              <span class="result-with-think__legend-item result-with-think__legend-item--user"><i></i> 用户输入</span>
              <span class="result-with-think__legend-item result-with-think__legend-item--knowledge"><i></i> 检索到的知识</span>
            </div>
            <div
              v-for="(part, i) in thinkParts"
              :key="i"
              class="result-with-think__think-content markdown-body"
              v-html="part"
            />
          </el-collapse-item>
        </el-collapse>
      </section>
      <div class="result-with-think__body-wrap">
        <span v-if="hasThink" class="result-with-think__body-label">最终回答</span>
        <slot name="output">
          <div v-if="resultHtml" class="result-with-think__body markdown-body" v-html="resultHtml" />
          <p v-else class="result-with-think__empty">{{ emptyMessage }}</p>
        </slot>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Loading } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    resultHtml: string
    thinkParts: string[]
    loading?: boolean
    emptyMessage?: string
    showLegend?: boolean
    loadingLabel?: string
    thinkHint?: string
  }>(),
  {
    thinkParts: () => [],
    loading: false,
    emptyMessage: '执行完成后将在此展示结果',
    showLegend: false,
    loadingLabel: '思考中...',
    thinkHint: '点击展开'
  }
)

const hasThink = computed(() => props.thinkParts.length > 0)

/** 流式生成中有思考内容时自动展开，便于实时查看思考链 */
const thinkCollapseActive = computed(() =>
  props.loading && props.thinkParts.length > 0 ? ['think'] : []
)
</script>

<style scoped>
.result-with-think {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-width: 100%;
  overflow: hidden;
}

.result-with-think__loading {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-color-secondary);
  font-size: 12px;
  margin-bottom: 8px;
}

.result-with-think__think {
  margin-bottom: 4px;
  max-width: 100%;
  overflow: hidden;
}

.result-with-think__collapse :deep(.el-collapse-item__header) {
  background: var(--think-title-bg);
  border: 1px solid var(--think-border);
  border-radius: 10px;
  padding: 10px 14px;
  font-size: 13px;
  height: auto;
  line-height: 1.4;
}

.result-with-think__collapse :deep(.el-collapse-item__wrap) {
  border: 1px solid var(--think-border);
  border-top: none;
  border-radius: 0 0 10px 10px;
  background: var(--think-bg);
}

.result-with-think__collapse :deep(.el-collapse-item__content) {
  padding: 14px 16px;
  overflow: hidden;
  max-width: 100%;
}

.result-with-think__think-title {
  font-weight: 700;
  color: var(--think-title-color);
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.result-with-think__think-icon {
  font-size: 16px;
  color: var(--think-icon-color);
}

.result-with-think__think-hint {
  margin-left: 10px;
  font-size: 11px;
  color: var(--think-icon-color);
  font-weight: 400;
}

.result-with-think__legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 20px;
  margin-bottom: 12px;
  padding: 8px 12px;
  background: var(--card-bg);
  border-radius: 8px;
  border: 1px solid var(--think-border);
  font-size: 11px;
  color: var(--text-color-secondary);
}

.result-with-think__legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.result-with-think__legend-item i {
  width: 10px;
  height: 10px;
  border-radius: 3px;
}

.result-with-think__legend-item--user i {
  background: var(--status-success-color);
}

.result-with-think__legend-item--knowledge i {
  background: var(--el-color-primary);
}

.result-with-think__think-content {
  font-size: 12px;
  line-height: 1.55;
  color: var(--text-color-secondary);
  overflow-x: hidden;
  word-break: break-word;
  overflow-wrap: break-word;
}

.result-with-think__think-content + .result-with-think__think-content {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--think-border);
}

.result-with-think__body-wrap {
  margin-top: 4px;
}

.result-with-think__body-label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.result-with-think__body {
  line-height: 1.72;
  position: relative;
  isolation: isolate;
  overflow: auto;
  overflow-x: hidden;
  word-break: break-word;
  overflow-wrap: break-word;
}

.result-with-think__body :deep(*) {
  max-width: 100%;
  box-sizing: border-box;
}

.result-with-think__body :deep(img) {
  display: block;
  max-width: 100% !important;
  height: auto !important;
  object-fit: contain;
}

.result-with-think__body :deep(table) {
  display: block;
  width: 100%;
  max-width: 100%;
  overflow-x: auto;
}

.result-with-think__body :deep(th),
.result-with-think__body :deep(td) {
  word-break: break-word;
  overflow-wrap: anywhere;
}

.result-with-think__body :deep(pre) {
  padding: 12px 14px;
  background: var(--markdown-code-bg);
  border-radius: var(--markdown-code-radius);
  overflow-x: auto;
  max-width: 100%;
  box-sizing: border-box;
}

.result-with-think__body :deep(code) {
  font-size: 13px;
  background: var(--markdown-code-bg);
  padding: 2px 6px;
  border-radius: var(--markdown-code-radius);
}

.result-with-think__empty {
  color: var(--placeholder-color);
  font-size: var(--placeholder-font-size);
  padding: 12px 0;
  margin: 0;
}
</style>
