import type { WorkflowToolDefinition } from './types'

export const muxiImageToolId = 'langgenius/muxi_image_tool/muxi_image/submit_text_to_image_task'

const IMAGE_MODEL_OPTIONS = [
  'FLUX.1-dev',
  'FLUX.2-klein-4B',
  'Kolors',
  'GLM-Image',
  'z-image-turbo',
  'LongCat-Image',
  'flux-1-schnell',
  'Qwen-Image-2512',
  'Z-Image',
  'Qwen-Image'
].map((value) => ({ value, label: value }))

export const muxiImageDefinition: WorkflowToolDefinition = {
  id: muxiImageToolId,
  label: 'MuXi 文生图（单节点）',
  provider_id: 'langgenius/muxi_image_tool/muxi_image',
  provider_type: 'api',
  provider_name: 'langgenius/muxi_image_tool/muxi_image',
  tool_name: 'submit_text_to_image_task',
  tool_label: '文生图（单节点）',
  settings: [],
  parameters: [
    {
      key: 'model',
      label: '模型',
      valueType: 'constant',
      default: 'Qwen-Image',
      options: IMAGE_MODEL_OPTIONS,
      placeholder: '选择生图模型'
    },
    {
      key: 'prompt',
      label: '提示词',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量（如开始节点.theme）'
    },
    {
      key: 'size',
      label: '尺寸',
      valueType: 'constant',
      default: '1024x1024',
      placeholder: '例如 1024x1024'
    },
    {
      key: 'image',
      label: '参考图（可选）',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量（URL 或 Base64）'
    },
    {
      key: 'user',
      label: '用户标识（可选）',
      valueType: 'variable',
      default: '',
      placeholder: '请选择上游变量'
    },
    {
      key: 'response_format',
      label: '返回格式',
      valueType: 'constant',
      default: 'url',
      options: [
        { value: 'url', label: 'url' },
        { value: 'b64_json', label: 'b64_json' }
      ]
    },
    {
      key: 'n',
      label: '图片数量',
      valueType: 'constant',
      inputType: 'number',
      default: '1',
      placeholder: '输入数字，当前仅支持 1'
    }
  ],
  outputVariables: [
    { name: 'image_url', type: 'String' },
    { name: 'image_urls', type: 'Array[String]' },
    { name: 'image_b64', type: 'String' },
    { name: 'created_at', type: 'String' },
    { name: 'error_message', type: 'String' }
  ],
  card: {
    inputFields: [
      { key: 'model', label: '模型' },
      { key: 'prompt', label: '提示词' },
      { key: 'size', label: '尺寸' },
      { key: 'response_format', label: '返回格式' }
    ],
    outputFields: [
      { key: 'image_url', label: '图片 URL' },
      { key: 'error_message', label: '错误信息' }
    ]
  }
}
