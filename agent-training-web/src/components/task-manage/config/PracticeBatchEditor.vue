<template>
  <el-dialog :model-value="true" :title="preview ? '核对判题规则' : '批量生成规则'" width="min(960px, 95vw)"
    top="6vh" append-to-body :close-on-click-modal="false" @close="emit('close')">
    <div class="batch-body">
      <template v-if="!preview">
        <div class="batch-row">
          <el-radio-group v-model="mode" aria-label="批量判定方式" :disabled="filling">
            <el-radio-button v-for="(label, value) in batchModes" :key="value" :value="value">{{ label }}</el-radio-button>
          </el-radio-group>
          <el-radio-group v-if="config.cases.length" v-model="replace" size="small" aria-label="应用方式" :disabled="filling">
            <el-radio-button :value="false" :disabled="config.cases.length >= practiceLimit">追加用例</el-radio-button>
            <el-radio-button :value="true">替换全部</el-radio-button>
          </el-radio-group>
        </div>
        <p v-if="replace && config.cases.length" class="batch-warning">确认应用时将替换现有 {{ config.cases.length }} 个用例及其全部检查项。保存草稿后才会写入服务器。</p>
        <div class="batch-fields">
          <label>输出变量
            <el-select v-model="output" aria-label="批量输出变量" :disabled="filling || outputs.length === 1">
              <el-option v-for="field in outputs" :key="field" :value="field" :label="field" />
            </el-select>
          </label>
          <label>执行要求
            <el-select v-model="action" aria-label="批量执行要求" placeholder="不限，按结果判分" filterable :disabled="filling">
              <el-option label="不限，按结果判分" value="" />
              <el-option v-for="(name, key) in actionNames" :key="key" :value="key" :label="name" />
            </el-select>
          </label>
        </div>
        <label v-if="mode === 'semantic'">共用评审标准
          <el-input v-model="criterion" type="textarea" :rows="2" :maxlength="1000" :disabled="filling"
            aria-label="共用评审标准" placeholder="例如，覆盖参考答案中的决议、负责人和期限，允许同义表达，不得添加未经证实的事实。" />
        </label>
        <div>
          <div class="batch-row">
            <b>用例数据</b>
            <el-button size="small" :disabled="filling || (!space && !pasting && !source)" @click="pasting = !pasting">
              {{ pasting ? '收起粘贴区' : '粘贴表格' }}
            </el-button>
          </div>
          <p>{{ hints[mode] }} 新行默认隐藏，勾选后才会公开输入和答案。</p>
        </div>
        <div v-if="pasting" class="batch-paste">
          <p>从 Excel 或 WPS 复制数据行，去掉表头。按 {{ columnNames.join('、') }} 的顺序粘贴，用制表符分列。</p>
          <el-input v-model="source" type="textarea" :rows="3" aria-label="表格数据" :disabled="filling"
            placeholder="每行一个用例。也可只粘贴输入，稍后补全答案。" />
          <el-button size="small" :disabled="filling || !source" @click="importTable(source)">导入到表格</el-button>
        </div>
        <div class="batch-table">
          <table aria-label="批量用例">
            <thead>
              <tr>
                <th class="narrow">行</th>
                <th v-for="(name, i) in columnNames" :key="i">{{ name }}</th>
                <th class="narrow">公开</th>
                <th class="narrow"></th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, i) in rows" :key="i">
                <td class="narrow">{{ i + 1 }}</td>
                <td v-for="(input, j) in inputs" :key="input.name">
                  <el-input v-model="row.values[j]" type="textarea" :autosize="autosize" :disabled="filling"
                    :aria-label="cellLabel(i, input.label)" :placeholder="input.required ? '必填' : '选填'"
                    @paste="pasteCells($event, i, j)" />
                </td>
                <td>
                  <el-input v-model="row.answer" type="textarea" :autosize="autosize" :disabled="filling"
                    :aria-label="cellLabel(i, answerLabel)" :placeholder="mode === 'words' ? '晴 | 拙政园 | 07:30' : answerLabel" />
                </td>
                <template v-if="mode === 'words'">
                  <td><el-input v-model="row.excluded" type="textarea" :autosize="autosize" :disabled="filling"
                    :aria-label="cellLabel(i, '排除词')" placeholder="选填" /></td>
                  <td><el-input v-model="row.example" type="textarea" :autosize="autosize" :disabled="filling"
                    :aria-label="cellLabel(i, '公开答案')" placeholder="默认拼接必含词" /></td>
                </template>
                <td class="narrow"><el-checkbox v-model="row.visible" :disabled="filling" :aria-label="cellLabel(i, '公开')" /></td>
                <td class="narrow">
                  <el-button text :icon="Delete" :disabled="filling" :aria-label="cellLabel(i, '删除')" @click="removeRow(i)" />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="batch-row">
          <el-button size="small" :icon="Plus" :disabled="filling || rows.length >= capacity" @click="rows.push(batchRow(inputs.length))">添加一行</el-button>
          <span>{{ rows.length }} / {{ capacity }} 行 · 已选 {{ publicCount }} 行公开</span>
        </div>
        <div v-if="mode === 'text' || mode === 'semantic'" class="batch-fill">
          <el-button v-if="filling" size="small" @click="stopFill">停止补全</el-button>
          <el-button v-else size="small" :disabled="!blanks || !!fillBlocked || !!source" @click="fill">
            用参考图补全空白答案
          </el-button>
          <p>{{ fillBlocked || (filling ? '剩余 ' + blanks + ' 行。停止后当前请求可能仍在运行。' : '仅运行已保存的教师参考图，调用模型会消耗额度。请核对补全结果。') }}</p>
        </div>
      </template>
      <template v-else>
        <div class="batch-row">
          <b>{{ output }} · {{ batchModes[mode] }} · {{ actionNames[action] || '不限执行过程' }}</b>
          <span>{{ preview.length }} 个用例 · {{ preview.reduce((sum, c) => sum + c.checks.length, 0) }} 条检查项</span>
        </div>
        <p v-if="mode === 'semantic'">评审标准为「{{ criterion }}」。{{ config.judgeModelId ? '沿用当前评分模型。' : '应用后，请在判题区域选择评分模型。' }}</p>
        <p v-if="action === 'knowledge-retrieval' && !config.datasetId">应用后，请选择判题共享知识库。</p>
        <p v-if="constantRisk" class="batch-warning" role="status">
          同一段固定文本可以满足全部用例的输出检查。建议补充答案不同的用例，或增加排除词。此提示未检查执行过程。
        </p>
        <div class="batch-table">
          <table aria-label="生成结果">
            <thead><tr><th>用例</th><th>输入</th><th>判分依据</th><th>学生可见答案</th></tr></thead>
            <tbody>
              <tr v-for="item in preview" :key="item.name">
                <td>{{ item.name }}</td>
                <td><div v-for="input in inputs" :key="input.name">{{ inputs.length > 1 ? input.label + ' · ' : '' }}{{ item.inputs[input.name] }}</div></td>
                <td><div v-for="check in item.checks" :key="check.id">{{ check.label }} · {{ check.referenceText ?? check.expected }}</div></td>
                <td><strong v-if="item.sample != null">{{ item.sample }}</strong><span v-else>隐藏</span></td>
              </tr>
            </tbody>
          </table>
        </div>
        <p :class="{ 'batch-warning': replace && config.cases.length }">
          {{ replace && config.cases.length ? '将替换原有 ' + config.cases.length + ' 个用例及其检查项。' : '保留现有用例。' }}
          应用后共 {{ retained.length + preview.length }} 个用例，其中 {{ totalPublic }} 个公开，{{ retained.length + preview.length - totalPublic }} 个隐藏。不会自动保存或发布。
        </p>
      </template>
    </div>
    <template #footer>
      <div class="batch-row">
        <p v-if="error" role="alert">{{ error }}</p>
        <span v-else>{{ preview ? '可返回修改输入和答案' : '每题至少一个公开样例和一个隐藏用例' }}</span>
        <div>
          <el-button @click="preview ? preview = null : emit('close')">{{ preview ? '返回修改' : '取消' }}</el-button>
          <el-button v-if="preview" type="primary" :disabled="disabled" @click="emit('apply', [...retained, ...preview])">
            {{ replace && config.cases.length ? '确认替换用例' : '应用到草稿' }}
          </el-button>
          <el-button v-else type="primary" :disabled="disabled || filling" @click="review">预览规则</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'
import type { GenericGradingCase, GenericGradingConfig } from '@/api/taskManageApi'
import labApi from '@/api/labApi'
import { actionNames } from '@/views/practice/practice'
import { acceptsConstantText, batchInputs, batchModes, batchRow, generatePracticeCases, practiceLimit, type BatchMode, type PracticeInput } from './practiceBatch'
import { parsePracticeTable } from './practiceTable'
import { fillPracticeAnswers } from './practiceReference'

const props = defineProps<{
  taskId: string
  config: GenericGradingConfig
  inputs: PracticeInput[]
  outputs: string[]
  disabled: boolean
  referenceDirty: boolean
}>()
const emit = defineEmits<{ close: []; apply: [cases: GenericGradingCase[]] }>()
const autosize = { minRows: 1, maxRows: 5 }
const hints = {
  text: '按原文比较，区分大小写和标点。',
  json: '填写对象或数组。对象字段顺序不限，数组顺序须一致。',
  words: '多个词用 | 分开。所有必含词均须出现，排除词不得出现。按子串匹配，请留意数字误匹配。',
  semantic: '每行一份参考答案，所有用例共用评审标准。'
}
const mode = ref<BatchMode>('text')
const output = ref(props.outputs[0] || '')
const criterion = ref('')
const action = ref('')
const replace = ref(props.config.cases.length >= practiceLimit)
const retained = computed(() => replace.value ? [] : props.config.cases)
const capacity = computed(() => practiceLimit - retained.value.length)
const rows = ref([batchRow(props.inputs.length)])
const source = ref('')
const pasting = ref(false)
const preview = shallowRef<GenericGradingCase[] | null>(null)
const constantRisk = computed(() => preview.value && acceptsConstantText([...retained.value, ...preview.value]))
const error = ref('')
const publicCount = computed(() => rows.value.filter(row => row.visible).length)
const totalPublic = computed(() => publicCount.value + retained.value.filter(item => item.sample != null).length)
const answerLabel = computed(() => ({ text: '期望答案', json: '期望 JSON', words: '必含词', semantic: '参考答案' })[mode.value])
const columnNames = computed(() => [
  ...props.inputs.map(input => input.label), answerLabel.value,
  ...(mode.value === 'words' ? ['排除词', '公开答案'] : [])
])
const cellLabel = (index: number, name: string) => '第 ' + (index + 1) + ' 行' + name
const lastEmpty = computed(() => {
  const row = rows.value[rows.value.length - 1]
  return !row.visible && !row.answer && !row.excluded && !row.example && !row.values.some(Boolean)
})
const space = computed(() => Math.max(0, capacity.value - rows.value.length + Number(lastEmpty.value)))
watch([rows, source, mode, action, output, criterion, replace], () => { error.value = '' }, { deep: true })

function removeRow(index: number) {
  rows.value.splice(index, 1)
  if (!rows.value.length) rows.value.push(batchRow(props.inputs.length))
}

function importTable(text: string) {
  try {
    const cells = parsePracticeTable(text, space.value, columnNames.value.length)
    if (!cells.length) throw new Error('请先粘贴用例数据')
    // 整批解析成功才更新表格。保留已有数据，只复用末尾的空白行。
    if (lastEmpty.value) rows.value.pop()
    rows.value.push(...cells.map(values => batchRow(props.inputs.length, values)))
    source.value = ''
    pasting.value = false
  } catch (e) {
    error.value = (e as Error).message
  }
}

function pasteCells(event: ClipboardEvent, row: number, column: number) {
  const text = event.clipboardData?.getData('text/plain')
  if (column || row !== rows.value.length - 1 || !lastEmpty.value || !text?.includes('\t') || pasting.value) return
  event.preventDefault()
  importTable(text)
}

const filling = ref(false)
const blanks = computed(() => rows.value.filter(row => !row.answer.trim()).length)
const fillBlocked = computed(() => props.referenceDirty ? '请先保存参考图改动。'
  : props.outputs.length !== 1 ? '仅支持一个文本输出的参考图。' : '')
let controller: AbortController | undefined
function stopFill() {
  controller?.abort()
  filling.value = false
}
onBeforeUnmount(stopFill)
async function fill() {
  if (filling.value || fillBlocked.value || props.disabled) return
  error.value = ''
  const current = new AbortController()
  controller = current
  filling.value = true
  try {
    const jobs = batchInputs(rows.value, props.inputs, retained.value)
      .map((inputs, index) => ({ inputs, index })).filter(job => !rows.value[job.index].answer.trim())
    await fillPracticeAnswers(jobs, output.value, (testCase, signal) =>
      labApi.previewGenericEvaluation(props.taskId, {
        testCase, datasetId: props.config.datasetId, practice: props.config.practice
      }, signal), current.signal, (index, answer) => {
        if (mode.value === 'semantic' && answer.length > 2000) throw new Error(cellLabel(index, '的参考答案超过 2000 字符'))
        rows.value[index].answer = answer
      })
  } catch (e) {
    if (!current.signal.aborted) error.value = (e as Error).message
  } finally {
    if (controller === current) filling.value = false
  }
}

function review() {
  if (source.value) {
    pasting.value = true
    error.value = '还有未导入的表格数据，请先导入或清空'
    return
  }
  if (filling.value || props.disabled || !props.config.practice) return
  try {
    preview.value = generatePracticeCases(rows.value, {
      inputs: props.inputs, settings: props.config.practice, output: output.value,
      mode: mode.value, criterion: criterion.value, action: action.value
    }, retained.value)
    error.value = ''
  } catch (e) {
    error.value = (e as Error).message
  }
}
</script>

<style scoped>
.batch-body {
  display: grid;
  grid-auto-rows: max-content;
  gap: 16px;
  max-height: 65dvh;
  overflow: auto;
  overscroll-behavior: contain;
  color: var(--student-text);
  padding: 2px;
}
.batch-body > * { min-width: 0; }
.batch-row, .batch-fill {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 14px;
  justify-content: space-between;
}
.batch-fill { justify-content: flex-start; }
.batch-body p, .batch-row span {
  color: var(--student-muted);
  font-size: 13px;
  line-height: 1.6;
  margin: 0;
  overflow-wrap: anywhere;
}
.batch-body .batch-warning { color: var(--practice-warm); }
.batch-row [role=alert] { color: var(--el-color-danger); margin: 0; text-align: left; }
.batch-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 225px), 1fr));
  gap: 12px;
}
.batch-body label, .batch-paste {
  display: grid;
  gap: 6px;
  font-size: 13px;
}
.batch-paste {
  background: var(--practice-paper);
  padding: 12px;
  border-radius: 8px;
}
.batch-paste .el-button { justify-self: end; }
.batch-table {
  overflow: auto;
  max-height: 45dvh;
  overscroll-behavior: contain;
  border: 1px solid var(--student-border);
  border-radius: 8px;
}
.batch-table table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  text-align: left;
}
.batch-table th, .batch-table td {
  padding: 8px;
  min-width: 145px;
  max-width: 340px;
  vertical-align: top;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
.batch-table th {
  position: sticky;
  top: 0;
  z-index: 1;
  background: var(--panel-bg);
  font-weight: 600;
}
.batch-table td { border-top: 1px solid var(--portal-line); }
.batch-table .narrow { min-width: 44px; width: 44px; text-align: center; white-space: nowrap; }
.batch-table td.narrow { line-height: 32px; }
.batch-table .el-button { padding: 6px; }
.batch-table .el-checkbox { margin: 0; }
.batch-table strong { color: var(--practice-deep); }
.batch-table span { color: var(--student-muted); }
.batch-table :deep(.el-textarea__inner) { padding-inline: 9px; }
</style>
