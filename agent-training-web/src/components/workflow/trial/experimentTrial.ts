import type { ComputedRef, InjectionKey } from 'vue'
import type { ExperimentTrial } from '@/api/labApi'

export const experimentTrialKey: InjectionKey<ComputedRef<ExperimentTrial | null>> = Symbol('experimentTrial')
