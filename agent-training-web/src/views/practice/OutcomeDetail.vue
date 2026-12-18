<template>
  <div v-if="item.sample" class="oj-stack">
    <div v-for="(q,i) in item.sample.dialogue" :key="i" class="oj-output">第 {{i+1}} 轮　{{q}}</div>
    <small>{{item.sample.dialogue?.length?'最后一轮输入':'输入'}}</small>
    <div class="oj-output">
      {{
        Object.entries(item.sample.inputs)
          .map(([k, v]) => k + ' = ' + v)
          .join('\n')
      }}
    </div>
    <div class="oj-between">
      <small>{{ liveExpected ? '本次查询对应的预期输出' : '预期输出' }}</small>
      <small>{{ sampleRule(item.sample) }}</small>
    </div>
    <div class="oj-output">{{ liveExpected || item.sample.expected }}</div>
    <small v-for="receipt in sources" :key="receipt">
      {{ receipt }}
      <a
        v-if="receipt.includes('Open-Meteo')"
        class="oj-link"
        href="https://open-meteo.com/"
        target="_blank"
        rel="noopener noreferrer"
      >
        天气来源
      </a>
    </small>
    <template v-if="item.output != null">
      <small>实际输出</small>
      <div class="oj-output">{{ item.output }}</div>
    </template>
    <template v-if="item.status === 'ERROR'">
      <p class="oj-status is-ERROR">本次评测未能确认，请稍后再试或联系教师核查。</p>
    </template>
    <p v-for="warning in warnings" :key="warning" class="oj-status is-FAILED">{{ warning }}</p>
    <div v-if="path.length" class="oj-path">
      <template v-for="(part, idx) in path" :key="idx">
        <span v-if="idx" aria-hidden="true">→</span>
        <b>{{ nodeNames[part] || nodeNames['tool:' + part] || part }}</b>
      </template>
    </div>
    <small v-if="limits.length && !item.usage">{{ limits.join(' · ') }}</small>
    <section v-if="hint" class="oj-stack oj-help">
      <div class="oj-between">
        <b>排查建议{{ hint.id ? ' · ' + nodeTitle(graph, hint.id) : '' }}</b>
        <button class="oj-link" v-if="hint.id && canFocus" @click="emit('focus', hint.id)">检查节点参数</button>
      </div>
      <div v-for="(tip, i) in hint.steps.slice(0, depth)" :key="i">{{ i + 1 }}. {{ tip }}</div>
      <button v-if="depth < hint.steps.length" class="oj-link" @click="depth++">
        {{ depth === 1 ? '查看参数提示' : '查看调试建议' }}
      </button>
    </section>
    <CaseReplay :item="item" :graph="graph" :can-focus="canFocus" @focus="emit('focus', $event)" />
    <slot />
  </div>
  <p v-else class="oj-note">隐藏用例只展示评测状态和权重。请尝试更换输入、检查边界条件和资源用量。</p>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import CaseReplay from './CaseReplay.vue'
import { advice, nodeTitle, type SnapshotGraph } from './practiceReview'
import type { PracticeOutcome } from '@/types/Practice'
import { nodeNames, sampleRule, actionNames } from './practice'
const props = defineProps<{ item: PracticeOutcome; graph?: SnapshotGraph | null; canFocus?: boolean }>()
const emit = defineEmits<{ focus: [id: string] }>()
const hint = computed(() => advice(props.item, props.graph))
const depth = ref(1)
watch(
  () => props.item,
  () => (depth.value = 1)
)
const liveExpected = computed(() => props.item.checks.find((c) => c.code === 'OJ:liveExpected')?.message)
const sources = computed(() =>
  props.item.checks.filter((c) => c.code === 'OJ:sourceReceipt').map((c) => c.message)
)
const path = computed(() => props.item.checks.find((c) => c.code === 'OJ:path')?.message.split(' → ') || [])
const limits = computed(() =>
  props.item.checks
    .filter((c) => ['OJ:steps', 'OJ:time', 'OJ:models', 'OJ:tools'].includes(c.code))
    .map((c) => c.message)
)
const warnings = computed(() => [
  ...new Set(
    props.item.checks
      .filter((c) => c.status === 'FAILED')
      .map((c) => {
        const action = props.item.sample?.action
        if (c.code !== 'OJ:action' || !action) return c.message
        if (action === 'teamwork') return c.message
        if (action === 'loop')
          return '循环未按要求退出。请检查退出条件是否读取了本轮写回的变量，或是否执行了退出循环节点。'
        if (action === 'no-tool') return '这条样例要求直接作答，请检查哪条路径触发了工具调用。'
        if (action === 'any-tool')
          return '本次运行没有调用工具。请检查流程是否执行了工具节点，或智能体是否实际调用了工具。'
        return (
          '本次运行没有满足“' +
          (actionNames[action] || action) +
          '”的要求。请对照下方实际路径，检查连线、分支和工具授权。'
        )
      })
  )
])
</script>
<style scoped>
.oj-help {
  padding: 12px;
  background: var(--practice-soft);
  border-radius: 8px;
  color: var(--practice-deep);
  line-height: 1.6;
}
.oj-help > .oj-link {
  justify-self: start;
}
.oj-path {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12px;
  color: var(--student-muted);
}
.oj-path b {
  border-radius: 5px;
  padding: 3px 7px;
  background: var(--practice-soft);
  color: var(--practice-deep);
}
</style>
