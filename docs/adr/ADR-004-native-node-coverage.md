# ADR-004 列表、分类、提取、代码和回答节点

节点遵循 [ADR-003](ADR-003-independent-workflow.md) 的控制流和类型约束。脚本隔离与二进制文档解析见 [ADR-005](ADR-005-native-chat-sandbox-tools-documents.md)。


## 7　列表、分类与参数提取

1. 列表操作读取标量数组。依次去重、按本地稳定顺序排序、截取，保留类型。空数组是合法输入。禁止把知识片段对象隐式转成一串 JSON 文本排序。
2. 问题分类和参数提取共用模型绑定和严格解析逻辑。每个实际执行的节点各请求一次模型。模型只选择预先声明的类别，或为预先声明的字段填值。必填、字段类型、数值范围、类别 ID、重名、额外字段及尾随内容都要校验。指令、输入是两条消息。模型内容只作数据，不作脚本或新的变量引用。
3. 分类出口和 IF 共用可达性检查、端口选择、步骤连线与跳过逻辑。无效回答进入显式失败，断连保持未知。不做隐式重试，不把无效分类归到第一类。模型响应检查点沿用 Lab 的节点日志，隐藏用例仍有独立预算。
4. 先验证纯列表、异常 JSON、未选出口和资源绑定，再由画布编辑、保存、重载。用打包服务验证模型调用次数、类型及同一请求重放。

字段校验借鉴 [JSON Schema 对象约束](https://json-schema.org/understanding-json-schema/reference/object) 和[结构化输出](https://developers.openai.com/api/docs/guides/structured-outputs/)。平台自己校验响应，兼容未提供服务端结构约束的对话接口。

## 计算、文档与回答

- `training.expr/1` 是受限数值表达式。限制长度、深度、步骤和精度，编译后执行。需要通用语言时，显式选取管理员已启用的隔离执行器。
- 文档提取绑定单个资料集和文档。运行前校验权限与文档修订，读取时再次检查，再按分段顺序拼接正文。隐藏用例不能借文档节点读取学员私人资料。
- `answer` 输出单个文本字段。`end` 可返回多个命名字段。聊天图的历史由服务端维护。

## 平台字段

所有示例都放在节点的 `data` 中。工作流包装与控制边沿用 [ADR-003](ADR-003-independent-workflow.md)。[结构化练习计划](../examples/structured-workflow.json)展示列表、分类、提取、计算和单轮回答配合的完整图。

| 类型 | 配置 | 输出与限制 |
| --- | --- | --- |
| `list-operator` | `selector`、`unique`、`order`、`offset`、`limit` | `result` 与 `length`。只收文本、数值或布尔数组。最多 256 项，排序为 keep、asc 或 desc。缺省保留前 32 项 |
| `question-classifier` | `model`、`query`、可选 `instruction`、2 至 8 个 `classes: [{id,name}]` | 返回 `class_id`、`class_name`。每个类别必须以自己的 ID 为 `port` 连到下游。显示名称可改，ID 保持稳定 |
| `parameter-extractor` | 同上，类别换为 1 至 12 个 `parameters: [{name,type,description?}]` | 每个字段各有一个同名输出，仅支持 string、number、boolean。重名、多余、缺失、类型不符及无效 JSON 都会失败 |
| `code` | `language: "training.expr/1"`、`code`、`variables: [{variable,value_selector}]` | `result`。最多 16 个数值变量，512 字符，24 层嵌套，128 条指令。加减乘、取余、负号、括号与 DECIMAL64 除法。有效数字和小数位绝对值上限均为 32，除零失败 |
| `document-extractor` | `dataset_id` 和 `document_id` 为固定 UUID | `text` 上限 64000 字符。按平台资料的分段顺序拼接，只保留启用且修订匹配的段落。不能把私有资料 ID 固化到跨环境任务包 |
| `answer` | `answer` 可使用 `{{#节点.字段#}}` | 只生成文本 `answer`，最长 64000 字符。需要多个输出时用 End |
