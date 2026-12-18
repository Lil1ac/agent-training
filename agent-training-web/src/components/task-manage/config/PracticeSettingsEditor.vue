<template>
  <div class="practice-settings">
    <div class="practice-row">
      <div>
        <b>发布到 Agent 题库</b>
        <p>允许学生在自由实验中反复作答。保存为草稿后还需发布。</p>
      </div>
      <el-switch
        :model-value="!!model.practice"
        aria-label="发布到 Agent 题库"
        :disabled="disabled"
        @change="toggle(Boolean($event))"
      />
    </div>
    <section v-if="model.practice && model.enabled" class="trial" aria-label="用例试评">
      <div class="practice-row">
        <b>{{ state.generated ? 'AI 草稿审核' : '用例试评' }}</b>
        <span>公开 {{ visible }} · 隐藏 {{ model.cases.length - visible }} · 总权重 {{ total }}</span>
        <div class="practice-actions">
          <el-button size="small" :loading="state.running && state.starter"
            :disabled="cannotRun" @click="trial.run(true)">试评学生起始图</el-button>
          <el-button size="small" type="primary" plain :loading="state.running && !state.starter"
            :disabled="cannotRun" @click="trial.run(false)">试评全部用例</el-button>
        </div>
      </div>
      <p v-if="referenceDirty">画布或题面有修改，请保存草稿后再试评。</p>
      <p v-else-if="state.generated">请核对题面、判题要求和各条输出。修改后可再次试评，审核完成后点击「发布任务」。</p>
      <p v-else>「试评全部用例」使用教师参考图。两种试评均使用已保存的画布和当前用例，调用模型时将消耗额度。</p>
      <p v-if="state.generated && acceptsConstantText(model.cases)" class="trial-warning">
        一份固定文本就能满足所有用例的答案要求。建议增加答案不同的用例或完善检查项。
      </p>
      <div v-if="state.running || state.rows.length || state.error" class="trial-summary" aria-live="polite">
        {{ state.starter ? '学生起始图' : '教师参考图' }}
        · {{ state.running ? '试评中' : state.rows.length === model.cases.length ? '试评完成' : '试评中断' }}
        · 已核对 {{ state.rows.length }} / {{ model.cases.length }} 条，{{ trial.passed }} 条通过
        <el-button v-if="state.running" text size="small" @click="trial.stop()" :disabled="state.stopping">
          {{ state.stopping ? '等待当前用例结束' : '当前用例结束后停止' }}
        </el-button>
      </div>
      <p v-if="state.loadingReport">正在读取后台试评进度…</p>
      <template v-if="state.report && !state.report.job.stale">
        <p v-if="state.report.job.stage === 'REPAIRING' && state.running">正在分析失败原因并修正参考工作流…</p>
        <p v-if="state.report.job.stage === 'RETESTING' && state.running">
          修正图复试中，已核对 {{ state.report.job.completed }} / {{ state.report.job.total }} 条。
        </p>
        <div v-if="state.report.analysis" class="trial-details">
          <b>{{ state.report.job.repaired ? '参考图已修正并通过复试' : 'AI 复核意见' }}</b>
          <p>{{ state.report.analysis }}</p>
          <details>
            <summary>查看首次试评和复试差异</summary>
            <div v-for="(entry, i) in state.report.answers" :key="i">
              {{ entry.result.name }}　初次{{ verdict(entry.result.status) }}
              <template v-if="state.report.retryAnswers[i]"> · 复试{{ verdict(state.report.retryAnswers[i]!.result.status) }}</template>
              <span v-if="entry.result.status !== 'PASSED'">　原输出 {{ entry.result.output || '无' }}</span>
            </div>
          </details>
        </div>
        <details v-if="trial.probes.length" class="probe-report" :open="!!escaped.length">
          <summary>错误解法检查 · 拦截 {{ caught }} / {{ trial.probes.length }} 种
            <span v-if="escaped.length" class="trial-warning"> · {{ escaped.length }} 种未拦截</span>
            <span v-if="unconfirmed"> · {{ unconfirmed }} 种未确认</span>
          </summary>
          <p>某个用例能识别错误解法，就记为已拦截。此检查供教师审核，不计入学生成绩。</p>
          <div v-for="probe in trial.probes" :key="probe.code" class="probe-line">
            <b :class="{ 'trial-warning': probe.status === 'escaped' }">
              {{ probe.status === 'caught' ? '已拦截' : probe.status === 'escaped' ? '未拦截' : '未确认' }}
            </b>
            <span>{{ probe.name }}　{{ probe.detail }}</span>
          </div>
        </details>
      </template>
      <ol v-if="state.rows.length">
        <li v-for="({ item, result }, i) in state.rows" :key="i">
          <details :open="result.status !== 'PASSED'">
            <summary>
              {{ item.sample == null ? '隐藏' : '公开' }} · {{ item.name }}
              <b :class="{ 'trial-warning': result.status !== 'PASSED' }">
                {{ result.status === 'PASSED' ? '通过' : result.status === 'FAILED' ? '不符合要求' : '评测异常' }}
              </b>
            </summary>
            <div class="trial-details">
              <div v-for="(input, key) in item.inputs" :key="key">输入 {{ key }}　{{ input }}</div>
              <div v-if="item.action">行为要求　{{ actionNames[item.action] || item.action }}</div>
              <div v-for="check in item.checks" :key="check.id">{{ check.label }}　{{ target(check) }}</div>
              <div>实际输出　{{ result.output ?? '未返回输出' }}</div>
              <div v-for="check in result.checks?.filter(c => c.status !== 'PASSED')" :key="check.code"
                class="trial-warning">{{ check.message }}</div>
              <div v-for="judge in result.judgments" :key="judge.code">语义评审　{{ judge.message }}</div>
              <div v-if="result.reason" class="trial-warning">{{ result.reason }}</div>
            </div>
          </details>
        </li>
      </ol>
      <p v-if="state.error" role="alert" class="trial-warning">{{ state.error }}。请检查后重新试评。</p>
    </section>
    <el-form v-if="model.practice" label-position="top" size="small" :disabled="disabled">
      <el-form-item label="题号">
        <el-input v-model="model.practice.code" maxlength="24" placeholder="例如 A1001" />
      </el-form-item>
      <el-form-item label="输入说明">
        <el-input type="textarea" v-model="model.practice.inputFormat" maxlength="2000" />
      </el-form-item>
      <el-form-item label="输出说明">
        <el-input type="textarea" v-model="model.practice.outputFormat" maxlength="2000" />
      </el-form-item>
      <el-form-item label="解题提示（每行一条，最多 8 条）">
        <el-input
          type="textarea"
          :model-value="model.practice.hints.join('\n')"
          @update:model-value="model.practice.hints = $event.split('\n')"
        />
      </el-form-item>
      <el-form-item label="公开题解（请勿填写隐藏答案）">
        <el-input type="textarea" v-model="model.practice.solution" :rows="3" maxlength="12000" />
      </el-form-item>
      <div class="practice-row">
        <div><b>可编辑题解画布</b>
          <p>{{model.practice.solutionGraph?'已附加公开副本。后续修改参考图不会自动更新此副本。':'默认不公开。学生可在独立实验区修改副本和运行样例。'}}</p>
        </div>
        <el-button size="small" :disabled="disabled||referenceDirty||!teacherGraph" @click="publishCopy">{{model.practice.solutionGraph?'更新公开副本':'附加公开副本'}}</el-button>
        <el-button v-if="model.practice.solutionGraph" size="small" :disabled="disabled" @click="delete model.practice.solutionGraph">移除副本</el-button>
      </div>
      <b>每个用例的资源上限</b>
      <p>留空表示不额外限制。0 次表示禁止调用。Token 统计模型输入和输出，执行时限包含模型等待时间。</p>
      <div class="practice-limits">
        <el-form-item v-for="field in fields" :key="field.key" :label="field.label">
          <el-input-number
            v-model="model.practice[field.key]"
            :min="field.min"
            :max="field.max"
            :precision="0"
            controls-position="right"
            placeholder="不限制"
            :aria-label="field.label"
          />
        </el-form-item>
      </div>
    </el-form>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { ElMessageBox } from 'element-plus'
import type { GenericGradingCheck, GenericGradingConfig } from '@/api/taskManageApi'
import type { PracticeTrial } from '@/views/practice/practiceTrial'
import { actionNames } from '@/views/practice/practice'
import { acceptsConstantText } from './practiceBatch'
const model = defineModel<GenericGradingConfig>({ required: true })
async function publishCopy() {
  if (!model.value.practice || !props.teacherGraph || props.referenceDirty) return
  const snapshot = JSON.parse(JSON.stringify(props.teacherGraph))
  const copy = snapshot.graph ? snapshot : {graph:snapshot}
  try {
    await ElMessageBox.confirm('发布后，所有学生都可以看到这份副本的节点、提示词、工具配置和连线。请确认没有隐藏用例、私有资料或个人信息。', '公开当前参考图的一份副本', {confirmButtonText:'附加到题解',type:'warning'})
    if(model.value.practice) model.value.practice.solutionGraph=copy
  } catch { /* 保持默认私有 */ }
}
const props = defineProps<{ teacherGraph?:unknown; disabled: boolean; referenceDirty: boolean; trial: PracticeTrial }>()
const state = props.trial.state
const cannotRun = computed(() => props.disabled || props.referenceDirty || state.running || state.loadingReport || !model.value.cases.length)
const escaped = computed(() => props.trial.probes.filter(probe => probe.status === 'escaped'))
const caught = computed(() => props.trial.probes.filter(probe => probe.status === 'caught').length)
const unconfirmed = computed(() => props.trial.probes.length - caught.value - escaped.value.length)
const verdict = (status: string) => status === 'PASSED' ? '通过' : status === 'FAILED' ? '未通过' : '未确认'
const fields = [
  { key: 'maxSteps', label: '执行步数', min: 1, max: 512 },
  { key: 'maxModels', label: '模型调用', min: 0, max: 256 },
  { key: 'maxTokens', label: 'Token 总量', min: 1, max: 1000000 },
  { key: 'maxTools', label: '工具调用', min: 0, max: 256 },
  { key: 'maxMillis', label: '执行时限（毫秒）', min: 1, max: 65000 }
] as const
const visible = computed(() => model.value.cases.filter((c) => c.sample != null).length)
const total = computed(() => model.value.cases.reduce((sum, c) => sum + (c.weight ?? 1), 0))
function target(check: GenericGradingCheck) {
  if (check.type === 'SEMANTIC') return [check.criterion, check.referenceText].filter(Boolean).join(' · ')
  const value = check.expected ?? check.values ?? check.valueType ?? check.citation
  return typeof value === 'object' ? JSON.stringify(value) : value
}
async function toggle(on: boolean) {
  if (on) {
    model.value.practice = { code: '', inputFormat: '', outputFormat: '', solution: '', hints: [] }
    model.value.enabled = true
  } else {
    try {
      await ElMessageBox.confirm(
        '关闭后会移除题面、权重、模拟环境和行为要求。用例将保留为普通隐藏用例，请重新核对判题规则。',
        '关闭题库模式'
      )
    } catch {
      return
    }
    model.value.practice = null
    model.value.cases.forEach((item) => {
      delete item.sample
      delete item.action
      delete item.weight
      delete item.exactTools
      delete item.scenario
    })
  }
}
</script>
<style scoped>
.practice-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.practice-actions .el-button {
  margin-left: 0;
}
.trial {
  margin: 12px 0 18px;
  padding: 14px;
  background: var(--practice-soft);
  border-radius: 8px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.trial .practice-row { justify-content: flex-start; }
.trial .practice-actions { margin-left: auto; }
.trial-summary {
  color: var(--practice-deep);
  font-weight: 600;
}
.trial ol { margin: 6px 0 0; padding-left: 22px; }
.trial summary { cursor: pointer; padding: 4px 0; }
.trial summary b { margin-left: 8px; color: var(--status-success-color); }
.trial .trial-warning { color: var(--status-fail-color); }
.probe-report { margin: 6px 0; }
.probe-report summary { color: var(--practice-deep); font-weight: 600; }
.probe-line { display: grid; grid-template-columns: 52px 1fr; gap: 8px; padding: 4px 0; overflow-wrap: anywhere; }
.trial-details {
  padding: 8px 12px;
  border-radius: 6px;
  background: var(--student-surface);
  white-space: pre-wrap;
}
.practice-settings {
  padding: 16px;
  border-bottom: 1px solid var(--student-border);
  font-size: 13px;
}
.practice-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.practice-settings p {
  margin: 5px 0;
  color: var(--student-muted);
  line-height: 1.6;
}
.practice-settings .el-form {
  margin-top: 12px;
}
.practice-limits {
  display: grid;
  gap: 8px;
  grid-template-columns: repeat(auto-fit, minmax(145px, 1fr));
}
.practice-limits .el-input-number {
  width: 100%;
}
</style>
