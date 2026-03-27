/**
 * 模型配置统一入口：可选模型列表、默认模型、默认参数、工厂方法。
 * 修改默认模型或增删模型时只改本文件即可。
 */

// ─── 默认模型与可选列表 ─────────────────────────────────────────────────────

/** 默认 LLM 模型名称（与 MODEL_META 中某键一致），新建节点与未选模型时使用 */
export const DEFAULT_LLM_MODEL_NAME = 'Qwen3-32B'

/** 模型元数据：下拉选项与「模型性格」文案，键为模型 id */
export const MODEL_META: Record<string, { label: string; personality?: string }> = {
  // ── Qwen3.5 系列 ──
  'Qwen3.5-122B-A10B': {
    label: 'Qwen3.5-122B-A10B',
    personality: 'Qwen3.5 最新旗舰，122B 参数 MoE 架构（激活 10B）。综合能力最强，支持工具调用与流式 Function Call，适合复杂推理与高质量对话。'
  },
  'Qwen3.5-27B': {
    label: 'Qwen3.5-27B',
    personality: 'Qwen3.5 系列 27B 密集模型，支持工具调用。在性能与效率之间取得良好平衡，适合中高复杂度任务。'
  },
  'Qwen3.5-35B-A3B': {
    label: 'Qwen3.5-35B-A3B',
    personality: 'Qwen3.5 系列 35B MoE 架构（仅激活 3B），支持工具调用。极致轻量高效，推理速度快，适合大规模部署与低延迟场景。'
  },

  // ── Qwen3 通用系列 ──
  [DEFAULT_LLM_MODEL_NAME]: {
    label: DEFAULT_LLM_MODEL_NAME,
    personality: 'Qwen3 32B 通用大模型，支持工具调用与流式 Function Call。平衡速度与效果，适合实训与快速验证，是默认推荐模型。'
  },
  'Qwen3-14B': {
    label: 'Qwen3-14B',
    personality: 'Qwen3 14B 密集模型，支持工具调用。中等规模均衡之选，适合对推理速度有一定要求的通用任务。'
  },
  'Qwen3-8B': {
    label: 'Qwen3-8B',
    personality: 'Qwen3 8B 轻量模型，支持工具调用。性价比优选，适合快速迭代与教学演示场景。'
  },
  'Qwen3-4B': {
    label: 'Qwen3-4B',
    personality: 'Qwen3 4B 超轻量模型，支持工具调用。适合资源受限或对延迟要求极高的场景，可用于边缘部署。'
  },
  'Qwen3-30B-A3B': {
    label: 'Qwen3-30B-A3B',
    personality: 'Qwen3 30B MoE 架构（激活 3B），支持工具调用。高效推理，以极低计算成本获得 30B 级别能力。'
  },
  'Qwen3-Next-80B-A3B-Instruct': {
    label: 'Qwen3-Next-80B-A3B-Instruct',
    personality: 'Qwen3-Next 实验性 80B MoE 模型（激活 3B），支持工具调用。下一代架构预览版，展示前沿技术路线。'
  },
  'Qwen3-30B-A3B-Instruct-2507': {
    label: 'Qwen3-30B-A3B-Instruct-2507',
    personality: 'Qwen3 30B MoE 2025年7月更新版。指令跟随与对齐能力进一步优化，适合需要高质量指令执行的场景。'
  },

  // ── Qwen3 代码专精 ──
  'Qwen3-Coder-30B-A3B-Instruct': {
    label: 'Qwen3-Coder-30B-A3B-Instruct',
    personality: 'Qwen3 代码专家 30B MoE 模型，支持工具调用与流式 Function Call。专为代码生成、补全与调试优化，适合编程辅助场景。'
  },

  // ── Qwen3 视觉语言系列 ──
  'Qwen3-VL-30B-A3B-Instruct': {
    label: 'Qwen3-VL-30B-A3B-Instruct',
    personality: 'Qwen3 视觉语言模型 30B MoE，支持图像理解与分析。可处理图片问答、图表解读、文档截图理解等多模态任务。'
  },
  'Qwen3-VL-8B-Instruct': {
    label: 'Qwen3-VL-8B-Instruct',
    personality: 'Qwen3 视觉语言模型 8B，支持图像理解。中等规模多模态模型，兼顾视觉能力与推理速度。'
  },
  'Qwen3-VL-4B-Instruct': {
    label: 'Qwen3-VL-4B-Instruct',
    personality: 'Qwen3 视觉语言模型 4B，支持图像理解。轻量级多模态方案，适合对速度敏感的视觉任务。'
  },

  // ── DeepSeek 系列 ──
  'DeepSeek-V3': {
    label: 'DeepSeek-V3',
    personality: 'DeepSeek V3 通用大模型，支持工具调用与流式 Function Call。综合能力强劲，在代码、数学、推理等多项基准上表现优异。'
  },
  'DeepSeek-R1': {
    label: 'DeepSeek-R1',
    personality: 'DeepSeek 推理专精模型，通过强化学习优化深度推理链。擅长数学、逻辑、编程等需要逐步思考的复杂问题。'
  },
  'DeepSeek-R1-Distill-Qwen-32B': {
    label: 'DeepSeek-R1-Distill-Qwen-32B',
    personality: 'DeepSeek-R1 推理能力蒸馏至 Qwen 32B 架构。保留较强推理链能力，同时获得更快的推理速度。'
  },
  'DeepSeek-R1-Distill-Qwen-14B': {
    label: 'DeepSeek-R1-Distill-Qwen-14B',
    personality: 'DeepSeek-R1 推理能力蒸馏至 Qwen 14B 架构。中等规模推理模型，平衡推理深度与效率。'
  },
  'DeepSeek-R1-Distill-Qwen-7B': {
    label: 'DeepSeek-R1-Distill-Qwen-7B',
    personality: 'DeepSeek-R1 推理能力蒸馏至 Qwen 7B 架构。轻量推理模型，适合快速推理验证。'
  },
  'DeepSeek-R1-Distill-Qwen-1.5B': {
    label: 'DeepSeek-R1-Distill-Qwen-1.5B',
    personality: 'DeepSeek-R1 推理能力蒸馏至 Qwen 1.5B 架构。超轻量推理模型，适合边缘部署与教学演示。'
  },
  'DeepSeek-Prover-V2-7B': {
    label: 'DeepSeek-Prover-V2-7B',
    personality: 'DeepSeek 数学证明专精模型 V2，7B 参数。专为数学定理证明与形式化推理设计，适合数学教育与研究。'
  },

  // ── DeepSeek / Paddle OCR 系列 ──
  'DeepSeek-OCR-2': {
    label: 'DeepSeek-OCR-2',
    personality: 'DeepSeek OCR 第二代模型，专精文字识别与文档内容理解。可从图片、扫描件中高精度提取文本信息。'
  },
  'DeepSeek-OCR': {
    label: 'DeepSeek-OCR',
    personality: 'DeepSeek OCR 模型，专精光学字符识别。可识别图片中的文字内容，适合文档数字化场景。'
  },
  'PaddleOCR-VL-1.5': {
    label: 'PaddleOCR-VL-1.5',
    personality: '百度 PaddleOCR 视觉语言模型 1.5 版。擅长通用 OCR、版面分析与表格识别，工业级文档理解能力。'
  },
  'PaddleOCR-VL': {
    label: 'PaddleOCR-VL',
    personality: '百度 PaddleOCR 视觉语言模型。通用 OCR 与版面分析，适合文档扫描件的结构化信息提取。'
  },

  // ── QwQ 推理系列 ──
  'QwQ-32B': {
    label: 'QwQ-32B',
    personality: 'QwQ 32B 推理模型，擅长深度思考与复杂逻辑推理。通过扩展思维链获得更准确的分析结果，适合数学与逻辑难题。'
  },
  'QwQ-32B-Preview': {
    label: 'QwQ-32B-Preview',
    personality: 'QwQ 32B 预览版，推理能力早期探索版本。适合体验推理模型的思考过程与能力边界。'
  },

  // ── InternVL 视觉系列 ──
  'InternVL3-78B': {
    label: 'InternVL3-78B',
    personality: '书生·万象第三代 78B 视觉语言模型，支持图像理解。顶级多模态能力，在图像问答、文档理解等任务上表现出色。'
  },
  'InternVL3-38B': {
    label: 'InternVL3-38B',
    personality: '书生·万象第三代 38B 视觉语言模型，支持图像理解。多模态能力与效率的良好平衡。'
  },
  'InternVL2.5-78B': {
    label: 'InternVL2.5-78B',
    personality: '书生·万象 2.5 代 78B 视觉语言模型，支持图像理解。成熟稳定的多模态方案，适合生产环境视觉任务。'
  },
  'InternVL2.5-26B': {
    label: 'InternVL2.5-26B',
    personality: '书生·万象 2.5 代 26B 视觉语言模型，支持图像理解。中等规模多模态模型，兼顾视觉能力与推理效率。'
  },
  'InternVL2-8B': {
    label: 'InternVL2-8B',
    personality: '书生·万象第二代 8B 视觉语言模型，支持图像理解。轻量级多模态方案，适合快速视觉问答。'
  },

  // ── Qwen2.5 系列 ──
  'Qwen2.5-72B-Instruct': {
    label: 'Qwen2.5-72B-Instruct',
    personality: 'Qwen2.5 72B 旗舰模型。大规模密集架构，综合能力强，适合对质量要求极高的通用任务。'
  },
  'Qwen2.5-32B-Instruct': {
    label: 'Qwen2.5-32B-Instruct',
    personality: 'Qwen2.5 32B 通用模型。中大规模密集架构，平衡能力与效率，适合大多数通用场景。'
  },
  'Qwen2.5-14B-Instruct': {
    label: 'Qwen2.5-14B-Instruct',
    personality: 'Qwen2.5 14B 通用模型。中等规模，适合对延迟敏感且需要较好综合能力的场景。'
  },
  'Qwen2.5-VL-32B-Instruct': {
    label: 'Qwen2.5-VL-32B-Instruct',
    personality: 'Qwen2.5 视觉语言模型 32B，支持图像理解。可进行图片分析、图表解读、OCR 等多模态任务。'
  },
  'Qwen2.5-Coder-32B-Instruct': {
    label: 'Qwen2.5-Coder-32B-Instruct',
    personality: 'Qwen2.5 代码专精模型 32B。在代码生成、补全、Debug 与代码理解等编程任务上表现优异。'
  },
  'Qwen2.5-Coder-14B-Instruct': {
    label: 'Qwen2.5-Coder-14B-Instruct',
    personality: 'Qwen2.5 代码专精模型 14B。中等规模编程助手，兼顾代码能力与推理速度。'
  },

  // ── Qwen2 系列 ──
  'Qwen2-VL-72B': {
    label: 'Qwen2-VL-72B',
    personality: 'Qwen2 视觉语言模型 72B，支持图像理解。大规模多模态模型，在复杂图像分析任务上能力突出。'
  },
  'Qwen2-Audio-7B-Instruct': {
    label: 'Qwen2-Audio-7B-Instruct',
    personality: 'Qwen2 音频理解模型 7B。支持语音输入的多模态模型，可进行语音转文字、音频分析等任务。'
  },
  'Qwen2-72B-Instruct': {
    label: 'Qwen2-72B-Instruct',
    personality: 'Qwen2 72B 旗舰模型。上一代大规模通用模型，综合能力成熟稳定。'
  },
  'Qwen2-7B-Instruct': {
    label: 'Qwen2-7B-Instruct',
    personality: 'Qwen2 7B 轻量通用模型。适合快速推理与资源受限场景，基础对话能力扎实。'
  },

  // ── GLM 智谱系列 ──
  'GLM-4-9B-0414': {
    label: 'GLM-4-9B-0414',
    personality: '智谱 GLM-4 9B 更新版（0414），支持工具调用与流式 Function Call。通用对话能力良好，适合多轮交互。'
  },
  'glm-4-9b-chat': {
    label: 'glm-4-9b-chat',
    personality: '智谱 GLM-4 9B 对话版。轻量级通用对话模型，响应快速，适合基础问答与聊天场景。'
  },

  // ── 其他特色模型 ──
  'MiniMax-M2.5': {
    label: 'MiniMax-M2.5',
    personality: 'MiniMax M2.5 大语言模型。擅长长文本处理与创意写作，在中文内容创作方面有独特优势。'
  },
  'Hunyuan-MT-Chimera-7B': {
    label: 'Hunyuan-MT-Chimera-7B',
    personality: '腾讯混元翻译模型 7B。专精多语言翻译任务，中英互译质量高，适合跨语言内容处理。'
  },
  'Fin-R1': {
    label: 'Fin-R1',
    personality: '金融推理专精模型。针对金融分析、风控、量化推理等垂直领域优化，适合金融实训场景。'
  },
  'Lingshu-32B': {
    label: 'Lingshu-32B',
    personality: '灵枢 32B 大语言模型。垂直领域优化，在特定行业知识与任务上具有针对性优势。'
  },
  'medgemma-4b-it': {
    label: 'medgemma-4b-it',
    personality: 'Google MedGemma 4B 医学模型。专为医疗健康领域设计，可辅助医学问答、临床推理与健康咨询。'
  },
  'Seed-X-PPO-7B': {
    label: 'Seed-X-PPO-7B',
    personality: '字节 Seed-X PPO 对齐优化模型 7B。通过 PPO 强化学习进行人类偏好对齐，输出更符合人类期望。'
  },
  'Align-DS-V': {
    label: 'Align-DS-V',
    personality: 'Align-DS-V 视觉对齐模型。在 DeepSeek 基础上进行视觉对齐优化，适合多模态对齐研究与应用。'
  },
  'internlm3-8b-instruct': {
    label: 'internlm3-8b-instruct',
    personality: '书生大模型第三代 8B 指令版。上海 AI 实验室出品，通用对话与指令跟随能力扎实，适合基础实训任务。'
  },
  'deepseek-coder-33B-instruct': {
    label: 'deepseek-coder-33B-instruct',
    personality: 'DeepSeek 代码专精模型 33B。在代码生成、理解与调试任务上表现出色，支持多种编程语言。'
  }
}

/** 重排模型元数据，键为 provider__model，供知识检索节点等使用 */
export const RERANK_MODEL_META: Record<
  string,
  { label: string; provider: string; model: string; params?: string[] }
> = {
  'langgenius/muxi/muxi__Qwen3-Reranker-8B': {
    label: 'Qwen3-Reranker-8B',
    provider: 'langgenius/muxi/muxi',
    model: 'Qwen3-Reranker-8B',
    params: []
  },
  'langgenius/muxi/muxi__Qwen3-Reranker-4B': {
    label: 'Qwen3-Reranker-4B',
    provider: 'langgenius/muxi/muxi',
    model: 'Qwen3-Reranker-4B',
    params: []
  },
  'langgenius/muxi/muxi__Qwen3-Reranker-0.6B': {
    label: 'Qwen3-Reranker-0.6B',
    provider: 'langgenius/muxi/muxi',
    model: 'Qwen3-Reranker-0.6B',
    params: []
  }
}

// ─── 默认提供商与参数 ─────────────────────────────────────────────────────

/** 默认模型提供商（Dify provider 路径） */
export const DEFAULT_LLM_PROVIDER = 'langgenius/muxi/muxi'

const DEFAULT_TEMPERATURE = 0.7

/** 模型 completion_params 的 DSL 类型（与 Dify 通义等一致） */
export interface CompletionParamsDSL {
  temperature?: number
  max_tokens?: number
  top_p?: number
  top_k?: number
  seed?: number
  repetition_penalty?: number
  enable_thinking?: boolean
  thinking_budget?: number
  [key: string]: number | boolean | undefined
}

/** 默认 completion_params，新建节点与弹窗默认值 */
export const DEFAULT_COMPLETION_PARAMS: CompletionParamsDSL = {
  temperature: DEFAULT_TEMPERATURE,
  max_tokens: 4096,
  top_p: 0.7,
  top_k: 50
}

// ─── 工厂方法 ─────────────────────────────────────────────────────────────

/** LLM 节点默认 model 对象 */
export function getDefaultLlmModel() {
  return {
    name: DEFAULT_LLM_MODEL_NAME,
    provider: DEFAULT_LLM_PROVIDER,
    mode: 'chat' as const,
    completion_params: { ...DEFAULT_COMPLETION_PARAMS }
  }
}

/** Agent 节点默认 model 值 */
export function getDefaultAgentModelValue() {
  return {
    provider: DEFAULT_LLM_PROVIDER,
    model: DEFAULT_LLM_MODEL_NAME,
    model_type: 'llm',
    mode: 'chat',
    completion_params: { ...DEFAULT_COMPLETION_PARAMS },
    type: 'model-selector'
  }
}
