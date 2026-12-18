// 示例图独立编写，使用平台节点协议。不会把教师参考图或隐藏用例拿来当节点例子。
// 只换输入即可比较三种真实的退出原因。第五处错字会留到第四轮之后。
export const loopCases = [
  { name: '保留原文', preserve: true, text: '我己经检查过，还要在接再厉。' },
  { name: '两处错字', preserve: false, text: '我己经检查过，还要在接再厉。' },
  { name: '五处错字', preserve: false, text: '我己经检查过，他也己经按步就班地改了，迫不急待地想在接再厉。' }
]
export interface SampleResources {
  document?: string
  handbook?: boolean
  endpoint?: 'geonames' | 'demo'
}
export function labExample(
  type: string,
  model: Record<string, unknown>,
  dataset?: string | null,
  resources: SampleResources = {}
) {
  const nodes: any[] = [],
    edges: any[] = []
  let example = '图书馆周末开放吗？'
  let focus = 'target'
  const question = ['start', 'question']
  const query = '{{#start.question#}}'
  function node(
    id: string,
    kind: string,
    title: string,
    data: Record<string, unknown>,
    x: number,
    y = 160,
    parentId?: string
  ) {
    nodes.push({ id, position: { x, y }, data: { type: kind, title, ...data }, ...(parentId ? { parentId } : {}) })
  }
  function link(source: string, target: string, port = 'source') {
    edges.push({ id: [source, port, target].join('-'), source, target, port })
  }
  function finish(source: string, field: string, value_type = 'string', x = 700) {
    node(
      'end',
      'end',
      '结束输出',
      { outputs: [{ variable: 'answer', value_selector: [source, field], value_type }] },
      x
    )
    link(source, 'end')
  }
  function split() {
    example = '好吃，价格合适，好吃'
    node('split', 'tool', '拆分列表', { tool: 'survey.split', arguments: { text: { ref: question } } }, 340)
    link('start', 'split')
  }
  node(
    'start',
    'start',
    '用户输入',
    {
      variables: [{ variable: 'question', type: 'paragraph', label: '实验输入', required: true, max_length: 4000 }]
    },
    30
  )
  if (type === 'file') {
    nodes[0].data.variables = [{ variable: 'question', type: 'file', label: '通知原件', required: true }]
    example = ''
    node(
      'target',
      'template-transform',
      '查看识别正文',
      {
        template: '{{body}}',
        variables: [{ variable: 'body', value_selector: question }]
      },
      360
    )
    link('start', 'target')
    finish('target', 'output')
    focus = 'start'
  } else if (type === 'start' || type === 'end') {
    focus = type
    finish('start', 'question', 'string', 400)
  } else if (type === 'answer') {
    node('target', type, '直接回复', { answer: '已收到你的问题。' + query }, 340)
    link('start', 'target')
  } else if (['if-else', 'variable-aggregator', 'question-classifier'].includes(type)) {
    example = '请帮我退款'
    const byModel = type === 'question-classifier'
    const first = byModel ? 'refund' : 'true',
      second = byModel ? 'other' : 'false'
    node(
      'branch',
      byModel ? type : 'if-else',
      byModel ? '意图识别' : '条件分支',
      byModel
        ? {
            model,
            query,
            instruction: '按顾客的问题选择类型',
            classes: [
              { id: first, name: '退款' },
              { id: second, name: '其他' }
            ]
          }
        : {
            cases: [
              {
                case_id: first,
                logical_operator: 'and',
                conditions: [{ variable_selector: question, comparison_operator: 'contains', value: '退款' }]
              }
            ]
          },
      335
    )
    link('start', 'branch')
    node('a', 'template-transform', '退款通道', { variables: [], template: '退款组' }, 650, 48)
    node('b', 'template-transform', '其他问题', { variables: [], template: '人工服务' }, 650, 298)
    link('branch', 'a', first)
    link('branch', 'b', second)
    node(
      'merge',
      'variable-aggregator',
      '变量聚合',
      {
        output_type: 'string',
        variables: [
          ['a', 'output'],
          ['b', 'output']
        ]
      },
      950
    )
    link('a', 'merge')
    link('b', 'merge')
    finish('merge', 'output', 'string', 1250)
    focus = type === 'variable-aggregator' ? 'merge' : 'branch'
  } else if (type === 'list-operator') {
    split()
    node(
      'target',
      type,
      '列表去重',
      {
        input_type: 'array[string]',
        selector: ['split', 'items'],
        order: 'keep',
        unique: true,
        offset: 0,
        limit: 8
      },
      645
    )
    link('split', 'target')
    finish('target', 'result', 'array[string]', 950)
  } else if (type.startsWith('iteration')) {
    split()
    node(
      'each',
      'iteration',
      '列表迭代',
      {
        start_node_id: 'entry',
        iterator_selector: ['split', 'items'],
        output_selector: ['target', 'output'],
        is_parallel: false,
        parallel_nums: 1,
        limit: 8
      },
      650,
      70
    )
    Object.assign(nodes[nodes.length - 1], { width: 610, height: 290 })
    node('entry', 'iteration-start', '迭代开始', {}, 30, 90, 'each')
    node(
      'target',
      'template-transform',
      '处理当前项',
      { template: '反馈「{{item}}」', variables: [{ variable: 'item', value_selector: ['each', 'item'] }] },
      240,
      100,
      'each'
    )
    link('split', 'each')
    link('entry', 'target')
    finish('each', 'output', 'array[string]', 1350)
    focus = type === 'iteration' ? 'each' : 'entry'
  } else if (type.startsWith('loop') || type === 'assigner') {
    const explicitExit = type === 'loop-end'
    example = loopCases[explicitExit ? 0 : 1].text
    if (explicitExit) {
      nodes[0].data.variables.push({
        variable: 'preserve',
        type: 'checkbox',
        label: '保留原文，不校对',
        required: false
      })
    }
    node(
      'loop',
      'loop',
      '循环校对',
      {
        start_node_id: 'entry',
        loop_count: 4,
        logical_operator: 'and',
        loop_variables: [
          { label: 'draft', var_type: 'string', value_type: 'variable', value: question },
          { label: 'done', var_type: 'boolean', value_type: 'constant', value: false }
        ],
        break_conditions: [{ variable_selector: ['loop', 'done'], comparison_operator: 'is', value: true }]
      },
      340,
      60
    )
    Object.assign(nodes[1], explicitExit ? { width: 1040, height: 417 } : { width: 825, height: 300 })
    node('entry', 'loop-start', '循环开始', {}, 20, explicitExit ? 184 : 94, 'loop')
    node(
      'fix',
      'tool',
      '逐处审校',
      { tool: 'writing.proofread', arguments: { text: { ref: ['loop', 'draft'] } } },
      explicitExit ? 445 : 200,
      explicitExit ? 239 : 90,
      'loop'
    )
    node(
      'write',
      'assigner',
      '变量赋值',
      {
        items: ['draft', 'done'].map((key, i) => ({
          variable_selector: ['loop', key],
          input_type: 'variable',
          operation: 'set',
          value: ['fix', i ? 'done' : 'text']
        }))
      },
      explicitExit ? 735 : 493,
      explicitExit ? 244 : 95,
      'loop'
    )
    link('start', 'loop')
    if (explicitExit) {
      node(
        'keep',
        'if-else',
        '需要保留原文吗',
        {
          cases: [
            {
              case_id: 'true',
              logical_operator: 'and',
              conditions: [{ variable_selector: ['start', 'preserve'], comparison_operator: 'is', value: true }]
            }
          ]
        },
        130,
        150,
        'loop'
      )
      node('break', type, '保留原文并退出', {}, 445, 68, 'loop')
      link('entry', 'keep')
      link('keep', 'break', 'true')
      link('keep', 'fix', 'false')
    } else link('entry', 'fix')
    link('fix', 'write')
    finish('loop', 'draft', 'string', explicitExit ? 1460 : 1250)
    // exit 与 loop_round 均来自引擎。不能由是否已有文字、是否达到预设轮次反推。
    nodes[nodes.length - 1].data.outputs.push(
      { variable: 'loop_round', value_selector: ['loop', 'loop_round'], value_type: 'number' },
      { variable: 'exit', value_selector: ['loop', 'exit'], value_type: 'string' }
    )
    focus =
      ({ 'loop-start': 'entry', 'loop-end': 'break', assigner: 'write' } as Record<string, string>)[type] || 'loop'
  } else {
    let field = 'text',
      kind = 'string',
      data: Record<string, unknown> = {},
      title = ''
    switch (type) {
      case 'llm':
        title = '大语言模型'
        data = {
          model,
          prompt_template: [
            { role: 'system', text: '把这句话改写得更礼貌。只输出改写结果。' },
            { role: 'user', text: query }
          ]
        }
        break
      case 'agent':
        title = '智能体'
        example = '广州明天几点日出？'
        data = {
          model,
          instruction: '用 sun.rise 查询城市的明日日出时间。参数 text 填写中文城市名，原样回复查询结果。',
          query,
          tools: ['sun.rise'],
          max_steps: 3,
          context_bytes: 8192
        }
        break
      case 'parameter-extractor':
        title = '参数提取'
        example = '姓名：周一，专业：新闻，岗位：摄影'
        field = 'name'
        data = {
          model,
          query,
          instruction: '提取报名人姓名',
          parameters: [{ name: 'name', type: 'string', description: '姓名' }]
        }
        break
      case 'template-transform':
        title = '模板转换'
        field = 'output'
        data = { template: '收到问题「{{msg}}」', variables: [{ variable: 'msg', value_selector: question }] }
        break
      case 'tool':
        title = '工具调用'
        example = '还要在接再厉'
        data = { tool: 'writing.proofread', arguments: { text: { ref: question } } }
        break
      case 'code':
        title = '代码计算'
        example = '25'
        field = 'result'
        kind = 'number'
        nodes[0].data.variables = [{ variable: 'question', label: '单价', type: 'number', required: true }]
        data = {
          language: 'training.expr/1',
          code: 'price * 0.8',
          variables: [{ variable: 'price', value_selector: question }]
        }
        break
      case 'knowledge-retrieval':
        title = '知识检索'
        if (resources.handbook) example = '录音间哪天开放？'
        field = 'result'
        kind = 'array[object]'
        data = {
          dataset_id: dataset || '',
          query_variable_selector: question,
          retrieval: { search_method: 'full_text_search', top_k: 3, reranking_enable: false }
        }
        break
      case 'document-extractor':
        title = '文档提取'
        // 文档提取读取指定文件的全文，与问题无关，避免给学生一个不起作用的输入。
        nodes[0].data.variables = []
        data = { dataset_id: dataset || '', document_id: resources.document || '' }
        break
      case 'http-request':
        title = 'HTTP 请求'
        field = 'body'
        if (resources.endpoint === 'geonames') {
          // 标识符按原文传递，避免数字节点转成带小数位的值，导致服务不接受。
          nodes[0].data.variables = [
            {
              variable: 'question',
              type: 'text-input',
              label: 'GeoNames 地名编号',
              required: true,
              max_length: 10
            }
          ]
          example = '1886760'
          data = { endpoint: 'geonames', arguments: { id: { ref: question } } }
        } else if (resources.endpoint === 'demo') {
          example = '天气'
          data = { endpoint: 'demo', arguments: { keyword: { ref: question } } }
        } else {
          example = ''
          data = { endpoint: '', arguments: {} }
        }
        break
      default:
        throw new Error('未找到这个实验节点')
    }
    node('target', type, title, data, 360)
    link('start', 'target')
    finish('target', field, kind)
    if (type === 'http-request') {
      // HTTP 节点拿到错误响应时同样会返回正文，带上状态码才能判断请求是否成功。
      nodes[nodes.length - 1].data.outputs.unshift({
        variable: 'status_code',
        value_selector: ['target', 'status_code'],
        value_type: 'number'
      })
    }
  }
  return { graph: { flowVersion: 'training.flow/1', nodes, edges }, focus, example }
}
