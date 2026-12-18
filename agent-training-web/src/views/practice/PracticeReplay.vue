<template>
  <el-button type="primary" link size="small" @click="open">逐步看</el-button>
  <el-dialog
    v-model="visible"
    title="试运行回看"
    width="min(860px,96vw)"
    top="9vh"
    destroy-on-close
    append-to-body
  >
    <div class="walk" v-if="current">
      <nav aria-label="执行步骤">
        <button
          v-for="(row, index) in rows"
          :key="index"
          type="button"
          :aria-current="index === cursor ? 'step' : undefined"
          @click="select(index)"
        >
          <span>{{ index + 1 }}</span>
          <div>
            <small v-if="row.scope">{{ row.scope }}</small>
            <b>{{ label(row.step) }}</b>
          </div>
        </button>
      </nav>
      <section :key="cursor" aria-live="polite">
        <h3>{{ current.scope || '步骤 ' + (cursor + 1) }} · {{ label(current.step) }}</h3>
        <p v-if="current.step.status?.toUpperCase() === 'UNKNOWN'">这一步尚未记录到结果。</p>
        <ExecutionDetailCard
          :step="current.step"
          :step-index="cursor"
          :all-steps="all"
          :trace="trace"
          :workflow-mode="workflowMode"
        />
      </section>
    </div>
    <template #footer>
      <div class="walk-footer">
        <small>只回看本次记录。并行迭代按列表顺序展示。</small>
        <div>
          <el-button :disabled="cursor === 0" @click="select(cursor - 1)">上一步</el-button>
          <span>{{ cursor + 1 }} / {{ rows.length }}</span>
          <el-button v-if="cursor + 1 < rows.length" type="primary" @click="select(cursor + 1)">下一步</el-button>
          <el-button v-else type="primary" @click="visible = false">回到画布</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import type { TimelineItem } from '@/utils/executionTraceParse'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import ExecutionDetailCard from '@/components/experiment-analysis/ExecutionDetailCard.vue'
import { nodeNames, walkthrough } from './practice'

const props = defineProps<{ items: TimelineItem[]; trace?: ExecutionTrace | null; workflowMode?: string }>()
const visible = ref(false)
const cursor = ref(0)
const rows = computed(() => walkthrough(props.items))
const current = computed(() => rows.value[cursor.value])
const all = computed(() => rows.value.map((r) => r.step))
const label = (step: ParsedStep) =>
  step.title?.trim() || nodeNames[step.node_type ?? ''] || step.node_type || '节点'
function open() {
  cursor.value = 0
  visible.value = true
}
async function select(index: number) {
  if (index < 0 || index >= rows.value.length) return
  cursor.value = index
  await nextTick()
  document
    .querySelector('.walk nav button[aria-current="step"]')
    ?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
}
// 运行记录被清空、切换或重置时，不能把新一轮的结果写到上次选中的步骤上。
watch(
  () => props.items,
  () => {
    visible.value = false
  }
)
</script>

<style scoped>
.walk {
  display: grid;
  grid-template-columns: minmax(170px, 28%) minmax(0, 1fr);
  height: min(56dvh, 550px);
  border: 1px solid var(--portal-line);
  border-radius: 10px;
  overflow: hidden;
}
.walk nav,
.walk section {
  overflow: auto;
  overscroll-behavior: contain;
}
.walk nav {
  background: var(--practice-paper);
  padding: 8px;
}
.walk nav button {
  background: transparent;
  display: flex;
  align-items: center;
  gap: 12px;
  text-align: left;
  width: 100%;
  color: var(--student-muted);
  padding: 11px 12px;
  border: 0;
  border-radius: 7px;
  cursor: pointer;
  font: inherit;
}
.walk nav button:hover {
  background: var(--student-hover);
}
.walk nav button[aria-current] {
  background: var(--practice-soft);
  color: var(--practice-deep);
}
.walk nav button span {
  font-variant-numeric: tabular-nums;
  min-width: 2ch;
}
.walk nav small,
.walk nav b {
  display: block;
  overflow-wrap: anywhere;
}
.walk nav small {
  margin-bottom: 4px;
}
.walk section {
  padding: 18px;
}
.walk h3 {
  margin: 0 0 14px;
  font-size: 16px;
  overflow-wrap: anywhere;
}
.walk-footer,
.walk-footer > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.walk-footer small {
  color: var(--student-muted);
}
@media (max-width: 620px) {
  .walk {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto minmax(0, 1fr);
  }
  .walk nav {
    display: flex;
  }
  .walk nav button {
    min-width: 135px;
  }
  .walk section {
    padding: 10px;
  }
}
</style>
