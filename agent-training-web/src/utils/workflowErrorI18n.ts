/**
 * 工作流 / 节点错误文案：将引擎返回的英文错误转为中文展示。
 */

const ERROR_MAP: { pattern: RegExp | string; message: string }[] = [
  {
    pattern: /operation .+ is not supported for type/i,
    message: '变量赋值操作与变量类型不匹配，请检查会话变量的类型和赋值方式。'
  },
  // 已有通用规则
  {
    pattern: /no prompt found in the llm configuration/i,
    message: 'LLM 节点未配置提示词，请在节点中正确配置 prompt 后再运行。'
  },
  {
    pattern: /provider .+ does not exist/i,
    message: '节点配置的模型供应商在当前执行工作区中不可用，请在该节点重新选择模型。'
  },
  {
    pattern: /failed to invoke model.*(?:model not exist|model not found)/i,
    message: '模型供应商返回该模型不存在，请选择当前账号可调用的模型，或联系管理员检查供应商配置。'
  },
  {
    pattern: /no (?:model|provider)/i,
    message: '未配置模型或提供商，请检查 LLM 节点配置。'
  },
  {
    pattern: /(?:api key|apikey|api_key).*(?:invalid|missing|required)/i,
    message: 'API Key 无效或未配置，请检查密钥设置。'
  },
  {
    pattern: /timeout|timed out/i,
    message: '请求超时，请稍后重试或检查网络与模型服务。'
  },
  {
    pattern: /rate limit/i,
    message: '请求频率超限，请稍后再试。'
  },
  {
    pattern: /connection (?:refused|error)|network error/i,
    message: '连接失败，请检查网络与服务是否可用。'
  },
  {
    pattern: /invalid (?:input|parameter|config)/i,
    message: '输入或配置无效，请检查节点参数。'
  },
  {
    pattern: /knowledge base|knowledge base not found/i,
    message: '知识库未找到或未正确配置，请检查知识检索节点。'
  },
  // A. LLM 节点专用（更具体规则优先）
  {
    pattern: /failed to parse structured output/i,
    message: '结构化输出解析失败，请检查模型返回格式与 schema 是否一致。'
  },
  {
    pattern: /(?:structured output schema|valid structured output schema|not valid JSON|must be a JSON object)/i,
    message: '结构化输出配置无效，请提供合法的 JSON schema。'
  },
  {
    pattern: /invalid context structure/i,
    message: '上下文结构无效，请检查知识检索或上下文配置。'
  },
  {
    pattern: /invalid prompt template type/i,
    message: 'Prompt 模板类型无效，请检查 LLM 节点配置。'
  },
  {
    pattern: /memory role prefix/i,
    message: '补全模型下记忆功能需要配置对话角色前缀。'
  },
  {
    pattern: /model .* not exist|model schema not found/i,
    message: '模型不存在或未找到模型配置，请检查模型与提供商设置。'
  },
  {
    pattern: /prompt type .* not supported|invalid prompt content type|prompt content type .* not supported/i,
    message: '当前不支持的 Prompt 类型或内容类型，请修改 LLM 节点配置。'
  },
  {
    pattern: /role .* is not supported/i,
    message: '当前不支持该消息角色，请检查 Prompt 配置。'
  },
  {
    pattern: /type is not supported by this model/i,
    message: '该模型不支持此类型，请更换类型或模型。'
  },
  {
    pattern: /variable .* not found/i,
    message: '未找到变量，请检查上游节点输出或变量名是否正确。'
  },
  // B. 其他节点通用（Code / HTTP / Tool / 知识库 / 条件 / 迭代等）
  {
    pattern: /(?:execution failed|syntax error|run error|code run)/i,
    message: '代码节点执行失败，请检查代码与依赖。'
  },
  {
    pattern: /(?:http .* error|request failed|status [45]\d{2})/i,
    message: 'HTTP 请求失败，请检查地址、参数与网络。'
  },
  {
    pattern: /tool .* (?:invocation )?failed|tool error/i,
    message: '工具调用失败，请检查工具配置与输入。'
  },
  {
    pattern: /retrieval failed|dataset .* not found/i,
    message: '检索失败或数据集未找到，请检查知识库配置。'
  },
  {
    pattern: /condition .* (?:invalid|error)|branch .* (?:invalid|error)/i,
    message: '条件或分支配置有误，请检查节点配置。'
  },
  {
    pattern: /iteration .* (?:error|failed)|loop .* (?:error|failed)/i,
    message: '迭代或循环执行出错，请检查循环配置与数据。'
  },
  {
    pattern: /parameter .* (?:required|invalid|not found)/i,
    message: '参数缺失或无效，请检查节点输入与变量。'
  },
  // 统计页常见长错误 → 简短中文，便于列表美观
  {
    pattern: /failed to invoke model.*(?:access denied|status code:\s*400).*overdue|access denied.*account is in good standing/i,
    message: '模型调用失败：访问被拒绝或账户欠费，请检查账号与余额。'
  },
  {
    pattern: /failed to invoke model/i,
    message: '模型调用失败，请检查模型配置与网络。'
  },
  {
    pattern: /working outside of application context|app\.app_context\(\)/i,
    message: '应用上下文未就绪（代码节点运行环境异常）。'
  },
  {
    pattern: /(?:toolinput|validation error).*field required|pydantic.*missing/i,
    message: '工具节点输入校验失败，请检查参数格式。'
  },
  {
    pattern: /single_retrieval_config is required/i,
    message: '知识检索节点未配置 single_retrieval_config。'
  },
  {
    pattern: /plugininvokeerror|sslerror|max retries exceeded|httpsconnectionpool/i,
    message: '网络或 SSL 连接失败，请检查网络与服务地址。'
  }
]

/** 统计列表等场景下，未匹配错误的最大展示长度，超出则截断为简短兜底 */
const FALLBACK_MAX_LENGTH = 56

/**
 * 将工作流/节点错误文案转为中文展示；未知错误返回通用中文提示或截断后的原文。
 */
export function workflowErrorToChinese(error: string | null | undefined): string {
  if (error == null || String(error).trim() === '') {
    return '执行失败，请检查工作流配置。'
  }
  const raw = String(error).trim()
  for (const { pattern, message } of ERROR_MAP) {
    if (typeof pattern === 'string' ? raw.toLowerCase().includes(pattern.toLowerCase()) : pattern.test(raw)) {
      return message
    }
  }
  if (raw.length > FALLBACK_MAX_LENGTH) {
    return `执行失败：${raw.slice(0, FALLBACK_MAX_LENGTH)}…`
  }
  return `执行失败：${raw}`
}
