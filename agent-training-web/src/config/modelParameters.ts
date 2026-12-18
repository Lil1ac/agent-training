import type { CompletionParamsDSL } from './defaultModel'

export const PLATFORM_OUTPUT_LIMIT = 4096

export function isEcnuChat(provider?: string, model?: string): boolean {
  return provider === 'platform' && (model === 'ecnu-plus' || model === 'ecnu-max')
}

/** 仅在新建、主动切换模型或确认参数时适配。不要在读取旧图时悄悄改写教学内容。 */
export function completionForModel(provider?: string, model?: string, source?: CompletionParamsDSL | null): CompletionParamsDSL {
  if (!isEcnuChat(provider, model)) return { ...source }
  const result: CompletionParamsDSL = {}
  if (source?.temperature != null) result.temperature = Math.min(1, Math.max(0, source.temperature))
  if (source?.top_p != null) result.top_p = Math.min(1, Math.max(0, source.top_p))
  if (source?.max_tokens != null) {
    result.max_tokens = Math.min(PLATFORM_OUTPUT_LIMIT, Math.max(1, Math.trunc(source.max_tokens)))
  }
  return result
}
