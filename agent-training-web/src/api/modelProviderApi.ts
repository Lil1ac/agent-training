import request from '@/utils/request'

interface Localized {
  zh_Hans?: string
  en_US?: string
}

interface FieldCondition {
  variable: string
  value: string
}

export interface CredentialField {
  variable: string
  label: Localized
  type: 'text-input' | 'secret-input' | 'select' | 'radio' | 'switch'
  required: boolean
  default?: string
  max_length?: number
  options?: { value: string; label: Localized; show_on?: FieldCondition[] }[]
  show_on?: FieldCondition[]
}

export interface PlatformCredential {
  id: string
  name: string
  modelType: string
  modelName: string
  active: boolean
}

export interface WorkflowProvider {
  configuration: {
    id: string
    provider: string
    definition: {
      label: Localized
      supported_model_types: string[]
      provider_credential_schema?: { credential_form_schemas: CredentialField[] }
      model_credential_schema?: { credential_form_schemas: CredentialField[] }
      legacyCredentialCount?: number
    }
    syncStatus: 'UNMANAGED' | 'PENDING' | 'SYNCED' | 'FAILED'
    revision: number
    syncedRevision: number
    syncError?: string
    syncedAt?: string
  }
  credentials: PlatformCredential[]
}

export interface ProviderSettings {
  encryptionReady: boolean
  providers: WorkflowProvider[]
}

export interface CredentialInput {
  name: string
  modelType?: string
  modelName?: string
  credentials?: Record<string, string | boolean>
}

const base = '/models/providers'
const credentialPath = (providerId: string, credentialId?: string) =>
  `${base}/${providerId}/credentials${credentialId ? '/' + credentialId : ''}`

export const modelProviderApi = {
  list: () => request.get<unknown, ProviderSettings>(base),
  discover: () => request.post<unknown, void>(`${base}/discover`, {}, { timeout: 40_000 }),
  save: (providerId: string, input: CredentialInput, credentialId?: string) => credentialId
    ? request.put<unknown, void>(credentialPath(providerId, credentialId), input, { sensitive: true })
    : request.post<unknown, { id: string }>(credentialPath(providerId), input, { sensitive: true }),
  activate: (providerId: string, credentialId: string) =>
    request.post<unknown, void>(`${credentialPath(providerId, credentialId)}/activate`),
  remove: (providerId: string, credentialId: string) =>
    request.delete<unknown, void>(credentialPath(providerId, credentialId)),
  synchronize: (providerId: string) => request.post<unknown, void>(`${base}/${providerId}/sync`)
}
