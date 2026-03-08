// import request, { sseRequest } from '@/utils/request'
// import type { ExecuteWorkflowRequest } from './types'

// // 工作流执行相关API
// const workflowApi = {
//   // 执行工作流
//   executeWorkflow: (requestBody: ExecuteWorkflowRequest, mode: 'run' | 'internal-run' = 'run') => {
//     console.log('[workflowApi] executeWorkflow 被调用', { requestBody, mode })
//     // 确保端点以斜杠开头
//     const endpoint = mode === 'run' ? '/executions/run' : '/executions/internal-run'
//     return request.post(endpoint, requestBody)
//   },
  
//   // 执行工作流（流式响应）
//   executeWorkflowStream: (
//     requestBody: ExecuteWorkflowRequest, 
//     mode: 'run' | 'internal-run' = 'run', 
//     onMessage?: (msg: string) => void, 
//     onError?: (err: any) => void, 
//     onComplete?: () => void
//   ) => {
//     console.log('[workflowApi] executeWorkflowStream 被调用', { requestBody, mode })
//     // 确保端点以斜杠开头
//     const endpoint = mode === 'run' ? '/executions/run' : '/executions/internal-run'
//     return sseRequest(endpoint, {
//       body: JSON.stringify(requestBody)
//     }, onMessage, onError, onComplete)
//   }
// }

// export default workflowApi
