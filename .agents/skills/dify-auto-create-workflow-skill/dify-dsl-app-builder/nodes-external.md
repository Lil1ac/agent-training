# 外部连接节点：http-request / tool / knowledge-retrieval

## HTTP Request 节点

`type: http-request`；调用外部 HTTP 接口，URL 和 body 中均可用 `{{#node.field#}}` 引用变量。

```yaml
data:
  authorization:
    type: no-auth         # no-auth | api-key | bearer | basic
  body:
    data: ''
    type: none            # none | json | form-data | x-www-form-urlencoded | raw-text
  desc: ''
  headers: ''
  method: GET             # GET | POST | PUT | DELETE | PATCH
  params: ''
  retry_config:
    enabled: false
    max_retries: 1
    retry_interval: 1000
    exponential_backoff:
      enabled: false
      multiplier: 2
      max_interval: 10000
  timeout:
    connect: 10
    read: 30
    write: 30
  title: 调用接口
  type: http-request
  url: 'http://example.com/api/{{#start.user_id#}}'
```

输出变量：`body`（string）、`status_code`（number）、`headers`（object）。

JSON body 示例：

```yaml
  body:
    type: json
    data: '{"key": "{{#start.value#}}"}'
```

带 Bearer Token 鉴权示例：

```yaml
  authorization:
    type: bearer
    config:
      token: '{{#env.API_TOKEN#}}'
```

---

## Tool 节点

`type: tool`；调用内置工具或插件工具。`provider_type: builtin` 为内置工具。

```yaml
data:
  desc: ''
  provider_id: time
  provider_name: time
  provider_type: builtin
  title: 获取当前时间
  tool_configurations:
    format:
      type: constant
      value: '%Y-%m-%d %H:%M:%S'
    timezone:
      type: constant
      value: Asia/Shanghai
  tool_description: A tool for getting the current time.
  tool_label: Current Time
  tool_name: current_time
  tool_node_version: '2'
  tool_parameters: {}
  type: tool
```

插件工具 `provider_type: api`，`provider_id` 为插件 ID。`tool_configurations` 的每个参数值可以是：
- `type: constant`：固定值
- `type: variable`：引用工作流变量（需在 `tool_parameters` 中配置 selector）
- `type: mixed`：包含模板变量的字符串

### 原生 MCP Tool 节点（直连 MCP）

Dify 原生 MCP provider 不需要先封装成 Dify 插件。先在 Dify 工具页注册 MCP server，Dify 会把 MCP provider 存入 `tool_mcp_providers`，并用 `server_identifier` 作为工作流运行时查找键。

源码依据：

- `dify/api/core/tools/entities/tool_entities.py`：`ToolProviderType.MCP = "mcp"`
- `dify/api/core/tools/tool_manager.py`：MCP 运行时通过 `get_provider(server_identifier=provider_id)` 查 provider
- `dify/api/services/tools/mcp_tools_manage_service.py`：`list_providers()` 默认 `for_list=false`，返回给前端的 provider `id` 是 `server_identifier`
- `dify/web/app/components/workflow/block-selector/tool/tool.tsx`：前端拖拽工具时写入 `provider_id: payload.id`、`provider_name: payload.name`、`provider_icon`、`tool_description`、`is_team_authorization`、`paramSchemas` 和 `params`

DSL 形态应尽量贴近 Dify 前端拖拽出来的节点。最小运行字段可以少一些，但用于导入后前端正确展示时建议带上这些 UI 字段：

```yaml
data:
  desc: 直接调用 MCP 服务中的工具。
  provider_id: <mcp_provider_id>            # 用 /workspaces/current/tools/mcp 返回的 id；通常是 server_identifier
  provider_type: mcp
  provider_name: <mcp_provider_display_name> # 用接口返回的 name，例如“高德地图”“联网搜索”，不要擅自等同 provider_id
  plugin_id: ''
  plugin_unique_identifier: ''
  provider_icon: <icon_or_signed_file_url>
  is_team_authorization: true
  title: 调用 MCP 工具
  tool_configurations: {}
  tool_label: <mcp_tool_name>
  tool_name: <mcp_tool_name>
  tool_description: <mcp_tool_description>
  tool_node_version: '2'
  tool_parameters:
    query:
      type: mixed
      value: '{{#start.query#}}'
  paramSchemas:
  - name: query
    type: string
    required: true
    form: llm
    label:
      en_US: query
      zh_Hans: query
    human_description:
      en_US: user query
      zh_Hans: user query
    llm_description: user query
  params:
    query: ''
  type: tool
```

参数规则：

- `tool_name` 必须等于 MCP `tools/list` 返回的工具名。
- `tool_parameters` 的 key 必须等于 MCP 工具 `inputSchema.properties` 的字段名。
- `paramSchemas` 来自 Dify MCP 工具接口返回的 `tools[].parameters`，不要手写猜字段；没有真实 schema 时先不要生成最终 DSL。
- `params` 是前端 UI 字段，key 与 `paramSchemas[].name` 一致，值通常为空字符串。
- 字符串、数字、布尔、对象参数都放在 `tool_parameters.<name>.value`；复杂对象用 `type: constant` 且 `value` 为对象。
- 需要引用上游节点变量时用 `type: mixed` 或 `type: variable`；模板字符串用 `{{#node_id.field#}}`。
- `tool_configurations` 对原生 MCP 通常为空，不要把 MCP server URL、headers、token 写进 DSL。
- `provider_name` 是展示名，不是运行时查找键；运行时查找用 `provider_id`。
- `provider_icon` 可以是 emoji 对象或 Dify 签名文件 URL；从接口/已有拖拽节点复制即可。

示例：

```yaml
data:
  desc: 直接调用高德 MCP 查询天气。
  provider_id: amap-mcp-server
  provider_type: mcp
  provider_name: 高德地图
  plugin_id: ''
  plugin_unique_identifier: ''
  provider_icon: /files/<file-id>/file-preview?timestamp=...
  is_team_authorization: true
  title: 高德天气 MCP
  tool_configurations: {}
  tool_label: maps_weather
  tool_name: maps_weather
  tool_description: 根据城市名称或者标准adcode查询指定城市的天气
  tool_node_version: '2'
  tool_parameters:
    city:
      type: mixed
      value: '{{#start.city#}}'
  paramSchemas:
  - name: city
    type: string
    required: true
    form: llm
    label:
      en_US: city
      zh_Hans: city
    human_description:
      en_US: 城市名称或者adcode
      zh_Hans: 城市名称或者adcode
    llm_description: 城市名称或者adcode
  params:
    city: ''
  type: tool
```

联网搜索 MCP 示例：

```yaml
data:
  desc: 直接调用联网搜索 MCP 获取近期信息。
  provider_id: websearch
  provider_type: mcp
  provider_name: 联网搜索
  plugin_id: ''
  plugin_unique_identifier: ''
  provider_icon:
    content: 🔗
    background: '#6366F1'
  is_team_authorization: true
  title: bailian_web_search
  tool_configurations: {}
  tool_label: bailian_web_search
  tool_name: bailian_web_search
  tool_description: 搜索可用于查询百科知识、时事新闻、天气等信息
  tool_node_version: '2'
  tool_parameters:
    query:
      type: mixed
      value: '{{#normalize_params.destination#}} 旅游 攻略 开放时间 风险提醒'
    count:
      type: constant
      value: 3
  paramSchemas:
  - name: query
    type: string
    required: true
    form: llm
    label:
      en_US: query
      zh_Hans: query
    human_description:
      en_US: user query in the format of string
      zh_Hans: user query in the format of string
    llm_description: user query in the format of string
  - name: count
    type: number
    required: false
    form: llm
    label:
      en_US: count
      zh_Hans: count
    human_description:
      en_US: number of search results
      zh_Hans: number of search results
    llm_description: number of search results
  params:
    query: ''
    count: ''
  type: tool
```

已知本仓库可参考 `dify-workflows/travel-agent/travel-agent-workflow.yml` 中 `provider_type: mcp` 的节点。

创建 DSL 前必须确认：

1. MCP server 已在 Dify 当前 workspace 注册并授权。
2. 通过 `/workspaces/current/tools/mcp` 或前端拖拽出的节点拿到真实 `provider_id`、`provider_name`、`provider_icon`、`is_team_authorization` 和工具列表。
3. 通过 `/workspaces/current/tool-provider/mcp/tools/<provider_id>`、`/workspaces/current/tools/mcp` 或 MCP `tools/list` 拿到真实工具名和参数 schema。
4. 导入后重新导出，确认 `provider_type: mcp`、`provider_id`、`provider_name`、`tool_name`、`paramSchemas`、`params`、参数名没有被改写。

---

## Knowledge Retrieval 节点

`type: knowledge-retrieval`；从知识库检索相关文档片段。`dataset_ids` 在 DSL 导出时已加密，导入时自动解密。

```yaml
data:
  dataset_ids:
  - <dataset_id>
  multiple_retrieval_config:
    reranking_enable: false
    reranking_mode: weighted_score
    score_threshold: null
    top_k: 4
    weights:
      keyword_setting:
        keyword_weight: 0
      vector_setting:
        embedding_model_name: text-embedding-3-large
        embedding_provider_name: langgenius/openai/openai
        vector_weight: 1
      weight_type: customized
  query_variable_selector:
  - start
  - query
  retrieval_mode: multiple    # multiple | single
  title: 知识检索
  type: knowledge-retrieval
```

输出变量：`result`（array[object]，`value_selector: [retrieval_node, result]`）。
