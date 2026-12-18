import type { EvaluationCaseResult } from '@/api/labApi'
import type { GenericGradingCase } from '@/api/taskManageApi'

// 预览接口会把多字段输出拼成 JSON。若另一窗口更新了参考图，不能把整份对象当成某一列的答案。
function looksLikeMultipleOutputs(text: string, output: string) {
  if (!text.trimStart().startsWith('{')) return false
  try {
    const keys = Object.keys(JSON.parse(text))
    return keys.length > 1 && keys.includes(output)
  } catch {
    return false
  }
}

/** 仅供单输出参考图使用。预览按行执行，不重试可能已经消耗模型额度的请求。 */
export async function fillPracticeAnswers(
  jobs: { index: number; inputs: Record<string, string> }[],
  output: string,
  preview: (testCase: GenericGradingCase, signal: AbortSignal) => Promise<EvaluationCaseResult>,
  signal: AbortSignal,
  onFilled: (index: number, answer: string) => void
): Promise<void> {
  for (const { index, inputs } of jobs) {
    if (signal.aborted) return
    const row = `第 ${index + 1} 行`
    const testCase: GenericGradingCase = {
      name: `参考答案${row}`,
      inputs: { ...inputs },
      checks: [
        { id: 'reference', label: '核对文本输出', type: 'FIELD_TYPE', output, outputFormat: 'TEXT', valueType: 'STRING' }
      ]
    }
    let result: EvaluationCaseResult
    try {
      result = await preview(testCase, signal)
    } catch (error) {
      if (signal.aborted) return
      throw new Error(`${row}试评失败，${error instanceof Error ? error.message : '请检查参考图和输入'}`)
    }
    if (signal.aborted) return
    const check = result.checks?.find(item => item.code === 'reference')
    if (result.status !== 'PASSED' || check?.status !== 'PASSED') {
      const reason = result.reason || result.checks?.find(item => item.status !== 'PASSED')?.message
      throw new Error(`${row}试评未通过，${reason || '请确认参考图返回了指定的文本字段'}`)
    }
    const answer = result.output
    if (typeof answer !== 'string' || !answer.trim()) throw new Error(`${row}未返回有效文本，请检查参考图`)
    if (answer.length > 4000) throw new Error(`${row}参考答案超过 4000 个字符，请手动填写`)
    if (looksLikeMultipleOutputs(answer, output)) throw new Error(`${row}可能包含多个输出字段，请手动核对`)
    onFilled(index, answer)
  }
}
