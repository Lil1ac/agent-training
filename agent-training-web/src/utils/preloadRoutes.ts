const moduleLoaders = import.meta.glob([
  '@/views/student/WorkflowWorkbench.vue',
  '@/components/workflow/WorkflowEditor.vue'
])

const onIdle = (callback: () => void) => {
  if (typeof window === 'undefined') return
  const idleCallback = (window as Window & {
    requestIdleCallback?: (cb: () => void, options?: { timeout: number }) => number
  }).requestIdleCallback

  if (typeof idleCallback === 'function') {
    idleCallback(callback, { timeout: 1200 })
    return
  }

  window.setTimeout(callback, 300)
}

const preloadByPath = (paths: string[]) => Promise.allSettled(
  paths
    .map((path) => moduleLoaders[path])
    .filter((loader): loader is () => Promise<unknown> => typeof loader === 'function')
    .map((loader) => loader())
)

export function scheduleWorkbenchPreload() {
  onIdle(() => {
    void preloadByPath([
      '@/views/student/WorkflowWorkbench.vue',
      '@/components/workflow/WorkflowEditor.vue'
    ])
  })
}
