<template>
  <section class="marker-info">
    <p class="summary">{{ description }}</p>
    <dl v-if="owner">
      <dt>所属{{ iteration ? '迭代' : '循环' }}</dt>
      <dd>{{ title(owner.id) }}</dd>
      <template v-if="iteration">
        <dt>输入列表</dt>
        <dd>{{ selector(owner.data.iterator_selector) }}</dd>
        <dt>每项收集</dt>
        <dd>{{ selector(owner.data.output_selector) }}</dd>
      </template>
      <template v-else>
        <dt>最多运行</dt>
        <dd>{{ owner.data.loop_count ?? 10 }} 轮</dd>
        <dt>循环变量</dt>
        <dd>{{ variables || '尚未设置' }}</dd>
      </template>
      <dt>{{ exiting ? '从这里进入' : '接下来执行' }}</dt>
      <dd>
        <div v-for="(step, index) in connections" :key="index">{{ step }}</div>
        <span v-if="!connections.length">还没有连接{{ exiting ? '上游' : '下游' }}节点</span>
      </dd>
    </dl>
    <p v-else>请把节点放在{{ iteration ? '列表迭代' : '循环' }}容器内。</p>
    <template v-if="exiting">
      <b>如何控制退出</b>
      <p>在上游“条件分支”里设置判断，把需要结束的出口连到这里。走到该出口后，本轮写入的变量仍会保留。</p>
      <p>
        回放中查看
        <code>exit</code>
        。显式退出为
        <code>break</code>
        ，满足循环条件为
        <code>condition</code>
        ，达到次数上限为
        <code>limit</code>
        。
      </p>
    </template>
    <template v-else-if="iteration">
      <b>每项可用的变量</b>
      <p>
        <code>item</code>
        是当前元素，
        <code>index</code>
        是它的序号。选中内部处理节点，在变量列表中引用它们。
      </p>
      <p>在“列表迭代”节点设置输入列表和收集字段。即使并行处理，返回结果仍按输入顺序排列。</p>
    </template>
    <template v-else>
      <b>每轮从哪里读取</b>
      <p>第一轮使用循环节点的初始值。后续轮次读取上一轮通过“变量赋值”写回的值。</p>
      <p>在“循环”节点里设置初始变量和退出条件。每轮写回后再判断是否继续。</p>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { generateDiff } from '@/utils/workflowSerializer'
import { nodeGuide } from '@/components/workflow/nodeGuide'

const props = defineProps<{ kind: 'loop-start' | 'loop-end' | 'iteration-start'; nodeId?: string }>()
const iteration = computed(() => props.kind === 'iteration-start')
const exiting = computed(() => props.kind === 'loop-end')
const description = computed(() =>
  exiting.value
    ? '执行到这里，结束当前循环，继续运行循环外的下一步。'
    : iteration.value
      ? '每取得一个列表元素，就从这里开始处理。'
      : '这是循环体的入口。每一轮都从这里开始。'
)

// 读取当前画布的有效图。已修改但尚未保存的变量名、连线和出口应与右侧说明一致。
const graph = computed(() => generateDiff())
const find = (id: string) => graph.value.nodes.find((n) => n.id === id)
const owner = computed(() => {
  const node = props.nodeId && find(props.nodeId)
  return node?.parentId ? find(node.parentId) : undefined
})
function title(id: string) {
  const data = find(id)?.data
  return data?.title || nodeGuide[data?.type]?.[0] || id
}
function selector(field: string[] | undefined) {
  return field?.length === 2 ? title(field[0]) + ' · ' + field[1] : '尚未选择'
}
const variables = computed(() =>
  owner.value?.data.loop_variables
    ?.map((row: { label: string }) => row.label)
    .filter(Boolean)
    .join('、')
)
const connections = computed(() =>
  graph.value.edges
    .filter((e) => (exiting.value ? e.target : e.source) === props.nodeId)
    .map((e) => {
      if (!exiting.value) return title(e.target)
      const data = find(e.source)?.data
      const branch = data?.cases?.findIndex((row: { case_id: string }) => row.case_id === e.port)
      const port = e.port === 'false' ? 'ELSE' : branch === 0 ? 'IF' : branch > 0 ? 'ELIF ' + branch : ''
      return title(e.source) + (port ? ' · ' + port : '')
    })
)
</script>

<style scoped>
.marker-info {
  display: grid;
  gap: 12px;
  color: var(--el-text-color-regular);
  font-size: 13px;
  line-height: 1.75;
  overflow-wrap: anywhere;
}
.marker-info p,
.marker-info dd {
  margin: 0;
}
.marker-info b,
.marker-info dd {
  color: var(--el-text-color-primary);
}
.marker-info dl {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: 8px 18px;
  margin: 0;
  padding: 14px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}
.marker-info dt {
  color: var(--el-text-color-secondary);
}
.marker-info code {
  color: var(--el-color-primary);
  font-size: 13px;
}
</style>
