# protocol 目录说明

标准协议编辑相关逻辑与子组件，从 `StandardProtocolEditor.vue` 拆出，便于维护与复用。

## 文件与职责

| 文件 | 对应界面/功能 |
|------|----------------|
| **useProtocolState.ts** | 协议数据与同步：维护 `localProtocol`、规范化、与父组件 v-model 同步。不对应具体 UI。 |
| **useStepActions.ts** | 步骤列表操作：当前选中步骤、增删改、拖拽排序、步骤命令（复制/删除/上移/下移）。对应右侧步骤列表与步骤详情切换。 |
| **useStepPolicy.ts** | 本步动作与策略：动作类型与表单、策略开关、连线规则、可编辑字段、与校验的同步。对应步骤详情里的「本步动作」折叠块。 |
| **useValidators.ts** | 校验规则：当前步骤的校验列表、弹窗状态、新增/编辑/删除/复制上一步。对应步骤详情里的「校验规则」折叠块与校验编辑弹窗。 |
| **useProtocolCanvas.ts** | 画布数据与选中状态：答案图、实时进度图、点选模式与选中节点。对应左侧「答案图 / 实时进度」两个 Tab 的数据与点击展示属性。 |
| **ProtocolTopbar.vue** | 页面最上方横条：说明文案、待修复提示、版本号、工具下拉（清空/修复重复 StepId/按 Index 重排）、导入、导出、新增步骤按钮。 |
| **ProtocolStepList.vue** | 右侧步骤列表视图：步骤数量、可拖拽排序的步骤卡片列表、每步的更多菜单（复制/上移/下移/删除）。 |
| **ProtocolCanvasTabs.vue** | 左侧画布区：答案图 / 实时进度 两个 Tab，内嵌 WorkflowCanvas 与右侧属性抽屉（PropertyPanel）。 |
| **ValidatorDialog.vue** | 校验规则编辑弹窗：选择校验类型（NODE_EXISTS/EDGE_EXISTS/FIELD_EQUALS）、填写节点 ID/边/字段路径/期望值，保存或取消。 |
| **JsonImportExportDialog.vue** | 协议 JSON 导入/导出弹窗：导入时粘贴 JSON 并应用，导出时展示并复制到剪贴板。 |
| **JsonFieldModal.vue** | 期望值 JSON 编辑小弹窗：在「配置字段」步骤中编辑复杂期望值时使用，支持格式化与应用。 |

## 使用方式

主入口为上一级目录的 `StandardProtocolEditor.vue`，其通过上述 composables 与子组件拼装整页，步骤详情的三个折叠块（引导信息、本步动作、校验规则）仍保留在主文件中以简化数据绑定。
