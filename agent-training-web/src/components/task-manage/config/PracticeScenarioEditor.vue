<template>
  <el-dialog :model-value="true" :title="editing ? '编辑用例环境' : '生成模拟环境用例'" append-to-body
    width="min(750px, 94vw)" :close-on-click-modal="false" @close="emit('close')">
    <div class="scenario">
      <el-form label-position="top" :disabled="loading" size="small">
        <div class="scenario-pair">
          <el-form-item label="环境类型">
            <el-select :model-value="scene.kind" aria-label="环境类型" @change="selectKind">
              <el-option v-for="(item, key) in examples" :key="key" :label="item.label" :value="key" />
            </el-select>
          </el-form-item>
          <el-form-item label="用例名称">
            <el-input v-model="name" aria-label="环境用例名称" maxlength="72" />
          </el-form-item>
        </div>
        <div class="scenario-pair">
          <el-form-item label="学生收到的问题">
            <el-input v-model="input" aria-label="环境问题" maxlength="4000" />
          </el-form-item>
          <el-form-item label="问题中的查询目标">
            <el-input v-model="scene.target" aria-label="查询目标" maxlength="100" />
          </el-form-item>
        </div>
        <p>{{ example.help }}</p>
        <div class="scene-table">
          <table>
            <thead><tr>
              <th>{{ example.key }}</th><th>{{ example.value }}</th>
              <th v-if="place">{{ place }}</th><th v-if="travel">开放时间</th><th>操作</th>
            </tr></thead>
            <tbody>
              <tr v-for="(row, i) in scene.rows" :key="i">
                <td><el-input v-model="row.key" :aria-label="example.key + (i + 1)" maxlength="100" /></td>
                <td>
                  <el-select v-if="options" v-model="row.value" :aria-label="example.value + (i + 1)">
                    <el-option v-for="entry in options" :key="entry" :value="entry" :label="entry" />
                  </el-select>
                  <el-input v-else v-model="row.value" :aria-label="example.value + (i + 1)" maxlength="300" />
                </td>
                <td v-if="place"><el-input v-model="row.place" :aria-label="place + (i + 1)" maxlength="80" /></td>
                <td v-if="travel"><el-input v-model="row.time" :aria-label="'开放时间' + (i + 1)" maxlength="5" placeholder="09:30" /></td>
                <td><el-button text type="danger" :disabled="scene.rows.length === 1" @click="scene.rows.splice(i, 1)">移除</el-button></td>
              </tr>
            </tbody>
          </table>
        </div>
        <el-button text type="primary" :disabled="scene.rows.length >= 24" @click="addRow">添加数据行</el-button>
        <div class="scene-options">
          <el-checkbox v-model="visible">公开本例输入和答案</el-checkbox>
          <el-checkbox v-model="scene.evidence">核验工具查询目标</el-checkbox>
          <el-checkbox v-if="scene.kind === 'stock'" :model-value="scene.format === 'count'"
            @change="scene.format = $event ? 'count' : undefined">仅输出数量</el-checkbox>
        </div>
        <div v-if="!editing" class="scene-options">
          <el-checkbox v-model="variants">自动增加隐藏变体</el-checkbox>
          <el-checkbox v-if="cases.length" v-model="replace">替换现有 {{ cases.length }} 个用例</el-checkbox>
        </div>
      </el-form>
      <p v-if="error" role="alert">{{ error }}</p>
      <section v-if="preview.length" class="scene-preview" aria-label="环境推导结果">
        <strong>环境推导结果 · {{ preview.length }} 个用例</strong>
        <div v-for="item in preview" :key="item.name">
          <span>{{ item.sample != null ? '公开' : '隐藏' }} · {{ item.name }}</span>
          <span>{{ item.inputs.question }}</span>
          <b>{{ item.checks[0]?.expected }}</b>
        </div>
      </section>
    </div>
    <template #footer>
      <el-button @click="emit('close')">取消</el-button>
      <el-button :loading="loading" @click="generate">预览结果</el-button>
      <el-button type="primary" :disabled="loading || !preview.length" @click="apply">
        {{ editing ? '应用修改' : replace ? '替换用例' : '添加用例' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import practice from '@/api/practiceApi'
import type { GenericGradingCase, PracticeScenario } from '@/api/taskManageApi'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import { practiceLimit } from './practiceBatch'

const props = defineProps<{ cases: GenericGradingCase[]; editing?: GenericGradingCase }>()
const emit = defineEmits<{ close: []; apply: [cases: GenericGradingCase[]] }>()
type Kind = PracticeScenario['kind']
type Example = { label: string; key: string; value: string; input: string; help: string; rows: PracticeScenario['rows'] }
const examples: Record<Kind, Example> = {
  stock: { label: '图书馆馆藏', key: '书名', value: '可借数量', input: '《活着》还可以借几本？',
    help: '馆藏查询工具会返回完整文本。勾选仅输出数量时，工作流还需要从中提取数字。',
    rows: [{ key: '活着', value: '3', place: '二楼' }, { key: '边城', value: '0', place: '三楼' }] },
  lookup: { label: '自定义查表', key: '查询名称', value: '返回值', input: '查找活动中心的位置',
    help: '数据查找工具按名称查询，原样返回对应的值。未找到时返回“未收录”。',
    rows: [{ key: '活动中心', value: '南楼' }, { key: '图书馆', value: '北楼' }] },
  travel: { label: '天气与场馆', key: '城市', value: '天气', input: '安排苏州一日游',
    help: '先查天气和推荐场馆，再查开放时间。按天气、场馆、时间的顺序输出，用空格分隔。',
    rows: [{ key: '苏州', value: '晴', place: '拙政园', time: '07:30' },
      { key: '杭州', value: '小雨', place: '浙江省博物馆', time: '09:00' }] },
  room: { label: '会议室预约', key: '会议室与时段', value: '当前状态', input: '帮我预约明天青竹厅14点',
    help: '预约空闲时段。检查预约结果和全部记录的最终状态，重复写入或误改其他时段均不通过。',
    rows: [{ key: '明天青竹厅14点', value: '空闲' }, { key: '明天青竹厅15点', value: '已预约' }] },
  order: { label: '取消订单', key: '订单编号', value: '当前状态', input: '请取消订单 A1024',
    help: '只能取消待发货的订单。检查工具环境的最终状态，其他订单必须保持不变。',
    rows: [{ key: 'A1024', value: '待发货' }, { key: 'B2048', value: '已发货' }] }
}

function exampleScene(kind: Kind): PracticeScenario {
  const rows = deepClone(examples[kind].rows)
  return { kind, rows, target: rows[0]!.key, evidence: true }
}
const scene = ref<PracticeScenario>(props.editing?.scenario ? deepClone(props.editing.scenario) : exampleScene('stock'))
const example = computed(() => examples[scene.value.kind])
const travel = computed(() => scene.value.kind === 'travel')
const place = computed(() => travel.value ? '推荐场馆' : scene.value.kind === 'stock' ? '所在楼层' : '')
const options = computed(() => scene.value.kind === 'room' ? ['空闲', '已预约']
  : scene.value.kind === 'order' ? ['待发货', '已发货', '已取消'] : null)
const name = ref(props.editing?.name || example.value.label)
const input = ref(props.editing?.inputs.question || example.value.input)
const visible = ref(!props.editing || props.editing.sample != null)
const variants = ref(!props.editing)
const replace = ref(false)
const error = ref('')
const loading = ref(false)
const preview = ref<GenericGradingCase[]>([])

watch([scene, name, input, visible, variants, replace], () => {
  preview.value = []
  error.value = ''
}, { deep: true })

function selectKind(kind: Kind) {
  scene.value = exampleScene(kind)
  if (!props.editing) name.value = examples[kind].label
  input.value = examples[kind].input
}

function addRow() {
  scene.value.rows.push({ key: '', value: options.value?.[0] || '', ...(place.value && { place: '' }),
    ...(travel.value && { time: '' }) })
}

function validate(items: GenericGradingCase[]) {
  const base = replace.value ? [] : props.cases.filter(item => item !== props.editing)
  if (base.length + items.length > practiceLimit) throw new Error('每题最多 12 个用例，请减少变体或移除已有用例。')
  const names = new Set(base.map(item => item.name.trim()))
  const signature = (item: GenericGradingCase) => stableStringify({
    inputs: item.inputs, kind: item.scenario?.kind, rows: item.scenario?.rows.slice().sort((a,b) => a.key.localeCompare(b.key))
  })
  const known = new Set(base.map(signature))
  for (const item of items) {
    if (names.has(item.name)) throw new Error('用例名称重复，请修改名称。')
    if (known.has(signature(item))) throw new Error('已存在相同问题和环境数据，请更换问题或数据。')
    names.add(item.name)
    known.add(signature(item))
  }
}

async function generate() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    const items = await practice.scenarios({ name: name.value, input: input.value, public: visible.value,
      scenario: scene.value, variants: variants.value })
    validate(items)
    preview.value = items
  } catch (e) {
    error.value = e instanceof Error ? e.message : '请检查环境数据、问题和查询目标。'
  } finally {
    loading.value = false
  }
}

async function apply() {
  const edited = props.editing
  if (!preview.value.length) return
  if (replace.value) {
    try {
      await ElMessageBox.confirm('将替换表单中的所有用例和检查项，保存后生效。', '替换全部用例',
        { confirmButtonText: '替换', cancelButtonText: '取消', type: 'warning' })
    } catch { return }
  }
  if (edited) {
    // 编辑环境数据只刷新平台推导项。教师自选的权重、动作和附加规则保持原样。
    const first = preview.value[0]!
    const updated = { ...edited, name: first.name, sample: first.sample ?? null, inputs: first.inputs,
      scenario: first.scenario, checks: [...first.checks, ...edited.checks.filter(c => c.id !== 'scenario-answer')] }
    emit('apply', props.cases.map(item => item === edited ? updated : item))
  } else {
    emit('apply', [...(replace.value ? [] : props.cases), ...preview.value])
  }
}
</script>

<style scoped>
.scenario { max-height: 63dvh; overflow: auto; overscroll-behavior: contain; padding: 0 6px; color: var(--student-text); }
.scenario-pair { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.scene-options { display: flex; flex-wrap: wrap; gap: 6px 20px; margin: 6px 0; }
.scene-table { overflow-x: auto; }
.scenario table { width: 100%; min-width: 420px; border-spacing: 5px; text-align: left; }
.scenario th { color: var(--student-muted); font-weight: 500; }
.scenario td:last-child { width: 58px; }
.scenario p { font-size: 13px; line-height: 1.65; color: var(--student-muted); margin: 2px 0 12px; }
.scenario [role=alert] { color: var(--status-fail-color); }
.scene-preview { background: var(--practice-soft); padding: 12px 16px; border-radius: 10px; font-size: 13px; color: var(--practice-deep); }
.scene-preview div { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 12px; padding-top: 10px; overflow-wrap: anywhere; }
@media (max-width: 540px) {
  .scenario-pair, .scene-preview div { grid-template-columns: 1fr; gap: 0; }
}
</style>
