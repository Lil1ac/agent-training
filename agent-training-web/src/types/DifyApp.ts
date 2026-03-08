export interface DifyApp {
  id: string
  name: string
  mode: string
  icon?: string
  icon_background?: string
  created_at?: number
}

export interface CreateAppRequest {
  appName: string
  appMode?: string
  mode?: string // Compatibility
  description?: string
}

export interface TestConnectionRequest {
  endpoint: string
  apiKey: string
}
