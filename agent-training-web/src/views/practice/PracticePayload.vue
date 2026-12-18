<template>
  <div class="payload">
    <template v-if="fields.length">
      <b v-if="exitLabel" class="exit-label">{{ exitLabel }}</b>
      <div v-for="field in fields" :key="field.key" class="field">
        <div class="oj-between">
          <b>{{ field.key }}</b>
          <small>{{ field.type }}</small>
        </div>
        <pre class="oj-output">{{ field.text }}</pre>
      </div>
      <details>
        <summary>查看原始 JSON</summary>
        <pre class="oj-output">{{ text }}</pre>
      </details>
    </template>
    <pre v-else class="oj-output">{{ text }}</pre>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { payloadFields } from './practiceReview'
import { nodeNames } from './practice'
const props = defineProps<{ text: string }>()
const fields = computed(() => payloadFields(props.text))
const exitLabel = computed(() => {
  const exit = fields.value.find((field) => field.key === 'exit')?.text
  const rounds = fields.value.find((field) => field.key === 'loop_round' && field.type === '数字')?.text
  const label = exit && nodeNames['loop:' + exit]
  return label && rounds ? '第 ' + rounds + ' 轮 · ' + label : ''
})
</script>

<style scoped>
.payload {
  display: grid;
  gap: 12px;
  grid-template-columns: minmax(0, 1fr);
  font-size: 13px;
  overflow-wrap: anywhere;
}
.exit-label {
  color: var(--practice-deep);
}
.oj-output {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 280px;
  overflow: auto;
  margin: 5px 0 0;
}
summary {
  cursor: pointer;
  color: var(--practice-deep);
}
</style>
