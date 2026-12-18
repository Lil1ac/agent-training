import { computed, inject, provide, type ComputedRef, type InjectionKey } from 'vue'

// 只投影画布需要的约束。实际判题和知识库授权仍由服务端核对发布版本。
interface PracticeContext {
  student: boolean
  datasetId?: string | null
}
const key: InjectionKey<ComputedRef<PracticeContext | null>> = Symbol('practice-context')

export function providePracticeContext(context: ComputedRef<PracticeContext | null>) {
  provide(key, context)
}

export function usePracticeContext() {
  return inject(
    key,
    computed(() => null)
  )
}

export function practiceNodeWarning(type: string, context: PracticeContext | null) {
  if (!context) return ''
  if (type === 'http-request') return '自动评测不访问外部接口'
  if (type === 'document-extractor') return '自动评测不读取全文'
  if (type === 'knowledge-retrieval' && context.student && !context.datasetId) return '本题未指定共享知识库'
  return ''
}
