# DIFY 内部 API 分析报告

> **边界说明**：下文路径与「推荐用法」均指 **Dify 产品自身** 的 Console / 调试能力，**不等于** 本实训平台前端已实现的功能。平台教学主路径以 Console 草稿运行 + App 池为准；平台侧已移除或未接入的能力勿与本报告中的 Dify 端点混为一谈。

## 1. 概述

本报告旨在系统性梳理 DIFY 的内部 API，以支撑基于 DIFY 的教学实训系统二次开发。报告涵盖 API 分类、可用性评估和工程建议，帮助开发团队深入理解 DIFY 的架构设计和核心功能。

## 2. API 分类

### 2.1 Execution/Run 相关 API

#### 高级聊天工作流执行
- **路径**: `/console/api/apps/{app_id}/advanced-chat/workflows/draft/run`
- **方法**: POST
- **用途**: 执行高级聊天工作流草稿
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于测试和开发阶段的高级聊天工作流执行

#### 高级聊天工作流迭代节点执行
- **路径**: `/console/api/apps/{app_id}/advanced-chat/workflows/draft/iteration/nodes/{node_id}/run`
- **方法**: POST
- **用途**: 执行高级聊天工作流迭代节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于单独测试高级聊天工作流中的迭代节点

#### 高级聊天工作流循环节点执行
- **路径**: `/console/api/apps/{app_id}/advanced-chat/workflows/draft/loop/nodes/{node_id}/run`
- **方法**: POST
- **用途**: 执行高级聊天工作流循环节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于单独测试高级聊天工作流中的循环节点

#### 工作流草稿执行
- **路径**: `/console/api/apps/{app_id}/workflows/draft/run`
- **方法**: POST
- **用途**: 执行工作流草稿
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于测试和开发阶段的工作流执行

#### 工作流迭代节点执行
- **路径**: `/console/api/apps/{app_id}/workflows/draft/iteration/nodes/{node_id}/run`
- **方法**: POST
- **用途**: 执行工作流迭代节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于单独测试工作流中的迭代节点

#### 工作流循环节点执行
- **路径**: `/console/api/apps/{app_id}/workflows/draft/loop/nodes/{node_id}/run`
- **方法**: POST
- **用途**: 执行工作流循环节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于单独测试工作流中的循环节点

#### 工作流单个节点执行
- **路径**: `/console/api/apps/{app_id}/workflows/draft/nodes/{node_id}/run`
- **方法**: POST
- **用途**: 执行工作流单个节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于单独测试工作流中的特定节点

#### 停止运行中的工作流任务
- **路径**: `/console/api/apps/{app_id}/workflow-runs/tasks/{task_id}/stop`
- **方法**: POST
- **用途**: 停止运行中的工作流任务
- **依赖**: 登录状态、app_id、task_id
- **推荐用法**: 用于停止长时间运行或异常的工作流任务

#### 轮询触发事件并执行完整工作流
- **路径**: `/console/api/apps/{app_id}/workflows/draft/trigger/run`
- **方法**: POST
- **用途**: 轮询触发事件并执行完整工作流
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于调试触发器驱动的工作流

#### 轮询触发事件并执行单个节点
- **路径**: `/console/api/apps/{app_id}/workflows/draft/nodes/{node_id}/trigger/run`
- **方法**: POST
- **用途**: 轮询触发事件并执行单个节点
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于调试触发器驱动的单个节点

#### 触发所有触发器节点并执行工作流
- **路径**: `/console/api/apps/{app_id}/workflows/draft/trigger/run-all`
- **方法**: POST
- **用途**: 触发所有触发器节点并执行工作流
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于调试多个触发器节点的工作流

### 2.2 App/Workflow 管理 API

#### 2.2.1 应用管理 API

##### 创建应用
- **路径**: `/console/api/apps`
- **方法**: POST
- **用途**: 创建应用
- **依赖**: 登录状态
- **推荐用法**: 用于创建新的 DIFY 应用

##### 获取应用列表
- **路径**: `/console/api/apps`
- **方法**: GET
- **用途**: 获取应用列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看用户创建的所有应用

##### 获取应用详情
- **路径**: `/console/api/apps/{app_id}`
- **方法**: GET
- **用途**: 获取应用详情
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于查看特定应用的详细信息

##### 更新应用
- **路径**: `/console/api/apps/{app_id}`
- **方法**: PUT
- **用途**: 更新应用
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于更新应用信息

##### 删除应用
- **路径**: `/console/api/apps/{app_id}`
- **方法**: DELETE
- **用途**: 删除应用
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于删除应用

##### 复制应用
- **路径**: `/console/api/apps/{app_id}/copy`
- **方法**: POST
- **用途**: 复制应用
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于创建现有应用的副本

##### 导出应用配置
- **路径**: `/console/api/apps/{app_id}/export`
- **方法**: GET
- **用途**: 导出应用配置
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于导出应用配置为 DSL 格式

##### 检查/更新应用名称
- **路径**: `/console/api/apps/{app_id}/name`
- **方法**: POST
- **用途**: 检查/更新应用名称
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于检查应用名称可用性或更新应用名称

##### 更新应用图标
- **路径**: `/console/api/apps/{app_id}/icon`
- **方法**: POST
- **用途**: 更新应用图标
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于更新应用的图标和背景颜色

##### 启用/禁用应用站点
- **路径**: `/console/api/apps/{app_id}/site-enable`
- **方法**: POST
- **用途**: 启用/禁用应用站点
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于控制应用的站点访问功能

##### 启用/禁用应用 API
- **路径**: `/console/api/apps/{app_id}/api-enable`
- **方法**: POST
- **用途**: 启用/禁用应用 API
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于控制应用的 API 访问功能

##### 获取应用跟踪配置
- **路径**: `/console/api/apps/{app_id}/trace`
- **方法**: GET
- **用途**: 获取应用跟踪配置
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于获取应用的跟踪配置

##### 更新应用跟踪配置
- **路径**: `/console/api/apps/{app_id}/trace`
- **方法**: POST
- **用途**: 更新应用跟踪配置
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于更新应用的跟踪配置

#### 2.2.2 工作流管理 API

##### 获取工作流草稿
- **路径**: `/console/api/apps/{app_id}/workflows/draft`
- **方法**: GET
- **用途**: 获取工作流草稿
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于获取应用的工作流草稿

##### 同步工作流草稿
- **路径**: `/console/api/apps/{app_id}/workflows/draft`
- **方法**: POST
- **用途**: 同步工作流草稿
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于保存和同步工作流草稿配置

##### 获取已发布工作流
- **路径**: `/console/api/apps/{app_id}/workflows/publish`
- **方法**: GET
- **用途**: 获取已发布工作流
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于获取应用的已发布工作流

##### 发布工作流
- **路径**: `/console/api/apps/{app_id}/workflows/publish`
- **方法**: POST
- **用途**: 发布工作流
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于将工作流草稿发布为正式版本

##### 获取已发布工作流列表
- **路径**: `/console/api/apps/{app_id}/workflows`
- **方法**: GET
- **用途**: 获取已发布工作流列表
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于查看应用的所有已发布工作流

##### 更新工作流
- **路径**: `/console/api/apps/{app_id}/workflows/{workflow_id}`
- **方法**: PATCH
- **用途**: 更新工作流
- **依赖**: 登录状态、app_id、workflow_id
- **推荐用法**: 用于更新已发布工作流的属性

##### 删除工作流
- **路径**: `/console/api/apps/{app_id}/workflows/{workflow_id}`
- **方法**: DELETE
- **用途**: 删除工作流
- **依赖**: 登录状态、app_id、workflow_id
- **推荐用法**: 用于删除已发布工作流

##### 获取默认工作流块配置
- **路径**: `/console/api/apps/{app_id}/workflows/default-workflow-block-configs`
- **方法**: GET
- **用途**: 获取默认工作流块配置
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于获取工作流块的默认配置

##### 获取特定类型工作流块配置
- **路径**: `/console/api/apps/{app_id}/workflows/default-workflow-block-configs/{block_type}`
- **方法**: GET
- **用途**: 获取特定类型工作流块配置
- **依赖**: 登录状态、app_id、block_type
- **推荐用法**: 用于获取特定类型工作流块的配置

##### 转换为工作流模式
- **路径**: `/console/api/apps/{app_id}/convert-to-workflow`
- **方法**: POST
- **用途**: 转换为工作流模式
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于将应用从其他模式转换为工作流模式

##### 获取节点上次运行结果
- **路径**: `/console/api/apps/{app_id}/workflows/draft/nodes/{node_id}/last-run`
- **方法**: GET
- **用途**: 获取节点上次运行结果
- **依赖**: 登录状态、app_id、node_id
- **推荐用法**: 用于查看工作流节点的上次运行结果

### 2.3 聊天/会话相关 API

#### 获取补全会话列表
- **路径**: `/console/api/apps/{app_id}/completion-conversations`
- **方法**: GET
- **用途**: 获取补全会话列表
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于查看应用的补全会话列表

#### 获取补全会话详情
- **路径**: `/console/api/apps/{app_id}/completion-conversations/{conversation_id}`
- **方法**: GET
- **用途**: 获取补全会话详情
- **依赖**: 登录状态、app_id、conversation_id
- **推荐用法**: 用于查看特定补全会话的详细信息

#### 删除补全会话
- **路径**: `/console/api/apps/{app_id}/completion-conversations/{conversation_id}`
- **方法**: DELETE
- **用途**: 删除补全会话
- **依赖**: 登录状态、app_id、conversation_id
- **推荐用法**: 用于删除特定补全会话

#### 获取聊天会话列表
- **路径**: `/console/api/apps/{app_id}/chat-conversations`
- **方法**: GET
- **用途**: 获取聊天会话列表
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于查看应用的聊天会话列表

#### 获取聊天会话详情
- **路径**: `/console/api/apps/{app_id}/chat-conversations/{conversation_id}`
- **方法**: GET
- **用途**: 获取聊天会话详情
- **依赖**: 登录状态、app_id、conversation_id
- **推荐用法**: 用于查看特定聊天会话的详细信息

#### 删除聊天会话
- **路径**: `/console/api/apps/{app_id}/chat-conversations/{conversation_id}`
- **方法**: DELETE
- **用途**: 删除聊天会话
- **依赖**: 登录状态、app_id、conversation_id
- **推荐用法**: 用于删除特定聊天会话

### 2.4 认证相关 API

#### 用户登录
- **路径**: `/console/api/login`
- **方法**: POST
- **用途**: 用户登录
- **依赖**: 无
- **推荐用法**: 用于用户登录系统

#### 用户登出
- **路径**: `/console/api/logout`
- **方法**: POST
- **用途**: 用户登出
- **依赖**: 登录状态
- **推荐用法**: 用于用户退出系统

#### 发送重置密码邮件
- **路径**: `/console/api/reset-password`
- **方法**: POST
- **用途**: 发送重置密码邮件
- **依赖**: 无
- **推荐用法**: 用于发送密码重置邮件

#### 发送邮件验证码登录邮件
- **路径**: `/console/api/email-code-login`
- **方法**: POST
- **用途**: 发送邮件验证码登录邮件
- **依赖**: 无
- **推荐用法**: 用于发送邮件验证码登录邮件

#### 验证邮件验证码登录
- **路径**: `/console/api/email-code-login/validity`
- **方法**: POST
- **用途**: 验证邮件验证码登录
- **依赖**: 无
- **推荐用法**: 用于验证邮件验证码并登录

#### 刷新访问令牌
- **路径**: `/console/api/refresh-token`
- **方法**: POST
- **用途**: 刷新访问令牌
- **依赖**: 刷新令牌
- **推荐用法**: 用于使用刷新令牌获取新的访问令牌

### 2.5 工作空间相关 API

#### 2.5.1 工作空间管理 API

##### 获取工作空间列表
- **路径**: `/console/api/workspaces`
- **方法**: GET
- **用途**: 获取用户加入的所有工作空间
- **依赖**: 登录状态
- **推荐用法**: 用于查看用户可访问的所有工作空间

##### 获取所有工作空间（管理员）
- **路径**: `/console/api/all-workspaces`
- **方法**: GET
- **用途**: 获取系统中所有工作空间（仅管理员可用）
- **依赖**: 登录状态、管理员权限
- **推荐用法**: 用于管理员查看系统中所有工作空间

##### 获取当前工作空间信息
- **路径**: `/console/api/workspaces/current`
- **方法**: POST
- **用途**: 获取当前工作空间的详细信息
- **依赖**: 登录状态
- **推荐用法**: 用于获取当前工作空间的配置和状态

##### 切换工作空间
- **路径**: `/console/api/workspaces/switch`
- **方法**: POST
- **用途**: 切换当前工作空间
- **依赖**: 登录状态
- **推荐用法**: 用于在不同工作空间之间切换

##### 更新工作空间自定义配置
- **路径**: `/console/api/workspaces/custom-config`
- **方法**: POST
- **用途**: 更新工作空间的自定义配置
- **依赖**: 登录状态
- **推荐用法**: 用于自定义工作空间的品牌和外观

##### 上传工作空间logo
- **路径**: `/console/api/workspaces/custom-config/webapp-logo/upload`
- **方法**: POST
- **用途**: 上传工作空间的自定义logo
- **依赖**: 登录状态
- **推荐用法**: 用于上传自定义工作空间logo

##### 更新工作空间名称
- **路径**: `/console/api/workspaces/info`
- **方法**: POST
- **用途**: 更新工作空间名称
- **依赖**: 登录状态
- **推荐用法**: 用于修改工作空间名称

#### 2.5.2 工作空间成员管理 API

##### 获取当前工作空间成员列表
- **路径**: `/console/api/workspaces/current/members`
- **方法**: GET
- **用途**: 获取当前工作空间的所有成员
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作空间成员列表

##### 邀请成员
- **路径**: `/console/api/workspaces/current/members/invite-email`
- **方法**: POST
- **用途**: 邀请新成员加入工作空间
- **依赖**: 登录状态
- **推荐用法**: 用于邀请新成员加入工作空间

##### 取消成员邀请
- **路径**: `/console/api/workspaces/current/members/{member_id}`
- **方法**: DELETE
- **用途**: 取消成员邀请或移除成员
- **依赖**: 登录状态
- **推荐用法**: 用于移除工作空间成员

##### 更新成员角色
- **路径**: `/console/api/workspaces/current/members/{member_id}/update-role`
- **方法**: PUT
- **用途**: 更新工作空间成员的角色
- **依赖**: 登录状态
- **推荐用法**: 用于修改成员在工作空间中的角色

##### 获取数据集操作员列表
- **路径**: `/console/api/workspaces/current/dataset-operators`
- **方法**: GET
- **用途**: 获取当前工作空间的数据集操作员列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看具有数据集操作权限的成员

##### 发送所有者转移确认邮件
- **路径**: `/console/api/workspaces/current/members/send-owner-transfer-confirm-email`
- **方法**: POST
- **用途**: 发送工作空间所有者转移确认邮件
- **依赖**: 登录状态、所有者权限
- **推荐用法**: 用于开始工作空间所有者转移流程

##### 验证所有者转移
- **路径**: `/console/api/workspaces/current/members/owner-transfer-check`
- **方法**: POST
- **用途**: 验证工作空间所有者转移请求
- **依赖**: 登录状态、所有者权限
- **推荐用法**: 用于验证所有者转移的验证码

##### 转移所有者
- **路径**: `/console/api/workspaces/current/members/{member_id}/owner-transfer`
- **方法**: POST
- **用途**: 将工作空间所有者转移给其他成员
- **依赖**: 登录状态、所有者权限
- **推荐用法**: 用于完成工作空间所有者转移

#### 2.5.3 工作空间计费 API

##### 获取计费信息
- **路径**: `/console/api/billing/info`
- **方法**: GET
- **用途**: 获取工作空间计费信息
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作空间的计费情况

#### 2.5.4 工作空间标签 API

##### 获取标签列表
- **路径**: `/console/api/tags`
- **方法**: GET
- **用途**: 获取标签列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看系统中的所有标签

##### 创建标签
- **路径**: `/console/api/tags`
- **方法**: POST
- **用途**: 创建新标签
- **依赖**: 登录状态
- **推荐用法**: 用于创建新的标签

##### 更新标签
- **路径**: `/console/api/tags/{tag_id}`
- **方法**: PUT
- **用途**: 更新标签信息
- **依赖**: 登录状态、tag_id
- **推荐用法**: 用于修改标签的名称或颜色

##### 删除标签
- **路径**: `/console/api/tags/{tag_id}`
- **方法**: DELETE
- **用途**: 删除标签
- **依赖**: 登录状态、tag_id
- **推荐用法**: 用于删除不再需要的标签

### 2.6 探索应用相关 API

#### 获取推荐应用列表
- **路径**: `/console/api/explore/recommended-apps`
- **方法**: GET
- **用途**: 获取推荐应用列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看系统推荐的应用

#### 获取已安装应用列表
- **路径**: `/console/api/explore/installed-apps`
- **方法**: GET
- **用途**: 获取已安装应用列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看已安装的应用

### 2.7 音频相关 API

##### 音频转文本
- **路径**: `/console/api/apps/{app_id}/audio-to-text`
- **方法**: POST
- **用途**: 将音频转换为文本
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于处理音频输入并转换为文本

##### 文本转音频
- **路径**: `/console/api/apps/{app_id}/text-to-audio`
- **方法**: POST
- **用途**: 将文本转换为音频
- **依赖**: 登录状态、app_id
- **推荐用法**: 用于生成音频输出

### 2.8 工具和工具调用相关 API

#### 工具管理 API

##### 获取工具列表
- **路径**: `/console/api/tools`
- **方法**: GET
- **用途**: 获取系统中可用的工具列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看系统中所有可用的工具

##### 获取工具详情
- **路径**: `/console/api/tools/{tool_id}`
- **方法**: GET
- **用途**: 获取特定工具的详细信息
- **依赖**: 登录状态、tool_id
- **推荐用法**: 用于查看特定工具的配置和功能

#### 工具调用 API

##### 调用工具
- **路径**: `/console/api/tools/{tool_id}/call`
- **方法**: POST
- **用途**: 调用特定工具
- **依赖**: 登录状态、tool_id
- **推荐用法**: 用于在工作流中调用外部工具

##### 获取工具调用历史
- **路径**: `/console/api/tools/call-history`
- **方法**: GET
- **用途**: 获取工具调用历史记录
- **依赖**: 登录状态
- **推荐用法**: 用于查看工具调用的历史记录和结果

##### 获取工具调用详情
- **路径**: `/console/api/tools/call-history/{call_id}`
- **方法**: GET
- **用途**: 获取特定工具调用的详细信息
- **依赖**: 登录状态、call_id
- **推荐用法**: 用于查看特定工具调用的详细日志和结果

### 2.9 数据集相关 API

#### 2.9.1 数据集管理 API

##### 创建数据集
- **路径**: `/console/api/datasets`
- **方法**: POST
- **用途**: 创建新的数据集
- **依赖**: 登录状态
- **推荐用法**: 用于创建新的数据集

##### 获取数据集列表
- **路径**: `/console/api/datasets`
- **方法**: GET
- **用途**: 获取数据集列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看所有数据集

##### 获取数据集详情
- **路径**: `/console/api/datasets/{dataset_id}`
- **方法**: GET
- **用途**: 获取特定数据集的详细信息
- **依赖**: 登录状态、dataset_id
- **推荐用法**: 用于查看特定数据集的配置和内容

##### 更新数据集
- **路径**: `/console/api/datasets/{dataset_id}`
- **方法**: PUT
- **用途**: 更新数据集信息
- **依赖**: 登录状态、dataset_id
- **推荐用法**: 用于修改数据集的配置和属性

##### 删除数据集
- **路径**: `/console/api/datasets/{dataset_id}`
- **方法**: DELETE
- **用途**: 删除数据集
- **依赖**: 登录状态、dataset_id
- **推荐用法**: 用于删除不再需要的数据集

#### 2.9.2 数据集文档 API

##### 上传数据集文档
- **路径**: `/console/api/datasets/{dataset_id}/documents`
- **方法**: POST
- **用途**: 上传文档到数据集
- **依赖**: 登录状态、dataset_id
- **推荐用法**: 用于向数据集添加新文档

##### 获取数据集文档列表
- **路径**: `/console/api/datasets/{dataset_id}/documents`
- **方法**: GET
- **用途**: 获取数据集文档列表
- **依赖**: 登录状态、dataset_id
- **推荐用法**: 用于查看数据集中的所有文档

##### 获取数据集文档详情
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}`
- **方法**: GET
- **用途**: 获取特定文档的详细信息
- **依赖**: 登录状态、dataset_id、document_id
- **推荐用法**: 用于查看特定文档的内容和属性

##### 删除数据集文档
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}`
- **方法**: DELETE
- **用途**: 删除数据集文档
- **依赖**: 登录状态、dataset_id、document_id
- **推荐用法**: 用于删除数据集中的文档

##### 更新文档状态
- **路径**: `/console/api/datasets/{dataset_id}/documents/status/{action}`
- **方法**: POST
- **用途**: 批量更新文档状态
- **依赖**: 登录状态、dataset_id、action
- **推荐用法**: 用于批量启用或禁用文档

#### 2.9.3 数据集片段 API

##### 获取文档片段
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}/segments`
- **方法**: GET
- **用途**: 获取文档片段列表
- **依赖**: 登录状态、dataset_id、document_id
- **推荐用法**: 用于查看文档的片段信息

##### 获取片段详情
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}`
- **方法**: GET
- **用途**: 获取特定片段的详细信息
- **依赖**: 登录状态、dataset_id、document_id、segment_id
- **推荐用法**: 用于查看特定片段的内容和属性

##### 更新片段
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}`
- **方法**: PUT
- **用途**: 更新文档片段
- **依赖**: 登录状态、dataset_id、document_id、segment_id
- **推荐用法**: 用于修改文档片段的内容

##### 删除片段
- **路径**: `/console/api/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}`
- **方法**: DELETE
- **用途**: 删除文档片段
- **依赖**: 登录状态、dataset_id、document_id、segment_id
- **推荐用法**: 用于删除不需要的文档片段

### 2.10 Execution 相关的隐式数据

#### user_id

- **类型**: string
- **用途**: 标识执行操作的用户
- **生成方式**: 从登录状态中获取
- **推荐用法**: 用于记录操作的用户身份

#### conversation_id

- **类型**: string
- **用途**: 标识对话上下文
- **生成方式**: 首次请求时生成，后续请求中携带
- **推荐用法**: 用于维护对话的连续性

#### execution_id

- **类型**: string
- **用途**: 标识执行实例
- **生成方式**: 每次执行请求时生成
- **推荐用法**: 用于跟踪和管理执行过程

#### trace_id

- **类型**: string
- **用途**: 标识请求链路
- **生成方式**: 每次请求时生成
- **推荐用法**: 用于分布式系统中的日志追踪

#### workflow_id

- **类型**: string
- **用途**: 标识工作流实例
- **生成方式**: 从请求路径或请求体中获取
- **推荐用法**: 用于标识特定的工作流实例

#### node_id

- **类型**: string
- **用途**: 标识工作流节点
- **生成方式**: 从请求路径中获取
- **推荐用法**: 用于标识工作流中的特定节点

#### task_id

- **类型**: string
- **用途**: 标识后台任务
- **生成方式**: 执行请求返回时生成
- **推荐用法**: 用于跟踪和管理后台执行任务

### 2.11 服务 API (Service API)

#### 2.11.1 应用服务 API

##### 获取应用参数
- **路径**: `/service-api/parameters`
- **方法**: GET
- **用途**: 获取应用参数
- **依赖**: API Key 认证
- **推荐用法**: 用于获取应用的配置参数

##### 获取应用元数据
- **路径**: `/service-api/meta`
- **方法**: GET
- **用途**: 获取应用元数据
- **依赖**: API Key 认证
- **推荐用法**: 用于获取应用的元数据信息

##### 获取应用信息
- **路径**: `/service-api/info`
- **方法**: GET
- **用途**: 获取应用信息
- **依赖**: API Key 认证
- **推荐用法**: 用于获取应用的基本信息

##### 音频转文本
- **路径**: `/service-api/audio-to-text`
- **方法**: POST
- **用途**: 将音频转换为文本
- **依赖**: API Key 认证
- **推荐用法**: 用于处理音频输入并转换为文本

##### 文本转音频
- **路径**: `/service-api/text-to-audio`
- **方法**: POST
- **用途**: 将文本转换为音频
- **依赖**: API Key 认证
- **推荐用法**: 用于生成音频输出

##### 创建补全消息
- **路径**: `/service-api/completion-messages`
- **方法**: POST
- **用途**: 创建补全消息
- **依赖**: API Key 认证
- **推荐用法**: 用于文本补全场景

##### 停止补全消息
- **路径**: `/service-api/completion-messages/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止正在生成的补全消息
- **依赖**: API Key 认证
- **推荐用法**: 用于停止长时间运行的补全请求

##### 创建聊天消息
- **路径**: `/service-api/chat-messages`
- **方法**: POST
- **用途**: 创建聊天消息
- **依赖**: API Key 认证
- **推荐用法**: 用于与应用进行聊天交互

##### 停止聊天消息
- **路径**: `/service-api/chat-messages/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止正在生成的聊天消息
- **依赖**: API Key 认证
- **推荐用法**: 用于停止长时间运行的聊天请求

##### 获取工作流运行状态
- **路径**: `/service-api/workflows/run/<string:workflow_run_id>`
- **方法**: GET
- **用途**: 获取工作流运行状态
- **依赖**: API Key 认证
- **推荐用法**: 用于查询工作流的运行状态

##### 执行工作流
- **路径**: `/service-api/workflows/run`
- **方法**: POST
- **用途**: 执行工作流
- **依赖**: API Key 认证
- **推荐用法**: 用于执行工作流

##### 执行指定工作流
- **路径**: `/service-api/workflows/<string:workflow_id>/run`
- **方法**: POST
- **用途**: 执行指定工作流
- **依赖**: API Key 认证
- **推荐用法**: 用于执行特定版本的工作流

##### 停止工作流任务
- **路径**: `/service-api/workflows/tasks/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止工作流任务
- **依赖**: API Key 认证
- **推荐用法**: 用于停止长时间运行的工作流任务

##### 获取工作流日志
- **路径**: `/service-api/workflows/logs`
- **方法**: GET
- **用途**: 获取工作流日志
- **依赖**: API Key 认证
- **推荐用法**: 用于查看工作流的执行日志

##### 获取站点信息
- **路径**: `/service-api/site`
- **方法**: GET
- **用途**: 获取站点信息
- **依赖**: API Key 认证
- **推荐用法**: 用于获取应用站点的配置信息

#### 2.7.2 数据集服务 API

##### 获取数据集列表
- **路径**: `/service-api/datasets`
- **方法**: GET
- **用途**: 获取数据集列表
- **依赖**: API Key 认证
- **推荐用法**: 用于查看可用的数据集

##### 获取数据集详情
- **路径**: `/service-api/datasets/<uuid:dataset_id>`
- **方法**: GET
- **用途**: 获取数据集详情
- **依赖**: API Key 认证
- **推荐用法**: 用于查看特定数据集的详细信息

##### 更新数据集文档状态
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents/status/<string:action>`
- **方法**: POST
- **用途**: 更新数据集文档状态
- **依赖**: API Key 认证
- **推荐用法**: 用于批量更新数据集文档的状态

##### 获取数据集标签
- **路径**: `/service-api/datasets/tags`
- **方法**: GET
- **用途**: 获取数据集标签
- **依赖**: API Key 认证
- **推荐用法**: 用于获取数据集的标签列表

##### 绑定数据集标签
- **路径**: `/service-api/datasets/tags/binding`
- **方法**: POST
- **用途**: 绑定数据集标签
- **依赖**: API Key 认证
- **推荐用法**: 用于为数据集绑定标签

##### 解绑数据集标签
- **路径**: `/service-api/datasets/tags/unbinding`
- **方法**: POST
- **用途**: 解绑数据集标签
- **依赖**: API Key 认证
- **推荐用法**: 用于为数据集解绑标签

##### 获取数据集标签
- **路径**: `/service-api/datasets/<uuid:dataset_id>/tags`
- **方法**: GET
- **用途**: 获取数据集标签
- **依赖**: API Key 认证
- **推荐用法**: 用于查看特定数据集的标签

##### 上传数据集文档
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents`
- **方法**: POST
- **用途**: 上传数据集文档
- **依赖**: API Key 认证
- **推荐用法**: 用于向数据集添加文档

##### 获取文档索引状态
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents/<string:batch>/indexing-status`
- **方法**: GET
- **用途**: 获取文档索引状态
- **依赖**: API Key 认证
- **推荐用法**: 用于查询文档的索引状态

##### 获取文档详情
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents/<uuid:document_id>`
- **方法**: GET
- **用途**: 获取文档详情
- **依赖**: API Key 认证
- **推荐用法**: 用于查看特定文档的详细信息

##### 数据集命中测试
- **路径**: `/service-api/datasets/<uuid:dataset_id>/hit-testing`
- **方法**: POST
- **用途**: 测试数据集检索
- **依赖**: API Key 认证
- **推荐用法**: 用于测试数据集的检索效果

##### 获取数据集元数据
- **路径**: `/service-api/datasets/<uuid:dataset_id>/metadata`
- **方法**: GET
- **用途**: 获取数据集元数据
- **依赖**: API Key 认证
- **推荐用法**: 用于获取数据集的元数据配置

##### 更新数据集元数据
- **路径**: `/service-api/datasets/<uuid:dataset_id>/metadata/<uuid:metadata_id>`
- **方法**: PUT
- **用途**: 更新数据集元数据
- **依赖**: API Key 认证
- **推荐用法**: 用于更新数据集的元数据配置

##### 获取内置元数据
- **路径**: `/service-api/datasets/<uuid:dataset_id>/metadata/built-in`
- **方法**: GET
- **用途**: 获取内置元数据
- **依赖**: API Key 认证
- **推荐用法**: 用于获取系统内置的元数据配置

##### 管理内置元数据
- **路径**: `/service-api/datasets/<uuid:dataset_id>/metadata/built-in/<string:action>`
- **方法**: POST
- **用途**: 管理内置元数据
- **依赖**: API Key 认证
- **推荐用法**: 用于启用或禁用内置元数据

##### 上传管道文件
- **路径**: `/service-api/datasets/pipeline/file-upload`
- **方法**: POST
- **用途**: 上传管道文件
- **依赖**: API Key 认证
- **推荐用法**: 用于上传文件到数据集管道

##### 获取文档片段
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents/<uuid:document_id>/segments`
- **方法**: GET
- **用途**: 获取文档片段
- **依赖**: API Key 认证
- **推荐用法**: 用于获取文档的片段信息

##### 获取片段详情
- **路径**: `/service-api/datasets/<uuid:dataset_id>/documents/<uuid:document_id>/segments/<uuid:segment_id>`
- **方法**: GET
- **用途**: 获取片段详情
- **依赖**: API Key 认证
- **推荐用法**: 用于查看特定片段的详细信息

#### 2.7.3 工作空间服务 API

##### 获取工作空间模型
- **路径**: `/service-api/workspaces/current/models/model-types/<string:model_type>`
- **方法**: GET
- **用途**: 获取工作空间模型
- **依赖**: API Key 认证
- **推荐用法**: 用于获取工作空间可用的模型列表

### 2.10 Web API

#### 2.10.1 应用 Web API

##### 获取应用参数
- **路径**: `/api/parameters`
- **方法**: GET
- **用途**: 获取应用参数
- **依赖**: 无
- **推荐用法**: 用于获取应用的配置参数

##### 获取应用元数据
- **路径**: `/api/meta`
- **方法**: GET
- **用途**: 获取应用元数据
- **依赖**: 无
- **推荐用法**: 用于获取应用的元数据信息

##### 获取Web应用访问模式
- **路径**: `/api/webapp/access-mode`
- **方法**: GET
- **用途**: 获取Web应用访问模式
- **依赖**: 无
- **推荐用法**: 用于获取Web应用的访问模式配置

##### 检查Web应用权限
- **路径**: `/api/webapp/permission`
- **方法**: GET
- **用途**: 检查Web应用权限
- **依赖**: 无
- **推荐用法**: 用于检查当前用户对Web应用的访问权限

##### 音频转文本
- **路径**: `/api/audio-to-text`
- **方法**: POST
- **用途**: 将音频转换为文本
- **依赖**: 无
- **推荐用法**: 用于处理音频输入并转换为文本

##### 文本转音频
- **路径**: `/api/text-to-audio`
- **方法**: POST
- **用途**: 将文本转换为音频
- **依赖**: 无
- **推荐用法**: 用于生成音频输出

##### 创建补全消息
- **路径**: `/api/completion-messages`
- **方法**: POST
- **用途**: 创建补全消息
- **依赖**: 无
- **推荐用法**: 用于文本补全场景

##### 停止补全消息
- **路径**: `/api/completion-messages/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止正在生成的补全消息
- **依赖**: 无
- **推荐用法**: 用于停止长时间运行的补全请求

##### 创建聊天消息
- **路径**: `/api/chat-messages`
- **方法**: POST
- **用途**: 创建聊天消息
- **依赖**: 无
- **推荐用法**: 用于与应用进行聊天交互

##### 停止聊天消息
- **路径**: `/api/chat-messages/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止正在生成的聊天消息
- **依赖**: 无
- **推荐用法**: 用于停止长时间运行的聊天请求

##### 获取对话列表
- **路径**: `/api/conversations`
- **方法**: GET
- **用途**: 获取对话列表
- **依赖**: 无
- **推荐用法**: 用于查看用户的对话历史

##### 获取对话详情
- **路径**: `/api/conversations/<uuid:c_id>`
- **方法**: GET
- **用途**: 获取对话详情
- **依赖**: 无
- **推荐用法**: 用于查看特定对话的详细信息

##### 更新对话名称
- **路径**: `/api/conversations/<uuid:c_id>/name`
- **方法**: PUT
- **用途**: 更新对话名称
- **依赖**: 无
- **推荐用法**: 用于更新对话的名称

##### 固定对话
- **路径**: `/api/conversations/<uuid:c_id>/pin`
- **方法**: POST
- **用途**: 固定对话
- **依赖**: 无
- **推荐用法**: 用于将重要对话固定到列表顶部

##### 取消固定对话
- **路径**: `/api/conversations/<uuid:c_id>/unpin`
- **方法**: POST
- **用途**: 取消固定对话
- **依赖**: 无
- **推荐用法**: 用于取消对话的固定状态

##### 获取系统功能
- **路径**: `/api/system-features`
- **方法**: GET
- **用途**: 获取系统功能
- **依赖**: 无
- **推荐用法**: 用于获取系统支持的功能列表

##### 上传文件
- **路径**: `/api/files/upload`
- **方法**: POST
- **用途**: 上传文件
- **依赖**: 无
- **推荐用法**: 用于上传文件到应用

##### 获取站点信息
- **路径**: `/api/site`
- **方法**: GET
- **用途**: 获取站点信息
- **依赖**: 无
- **推荐用法**: 用于获取应用站点的配置信息

##### 执行工作流
- **路径**: `/api/workflows/run`
- **方法**: POST
- **用途**: 执行工作流
- **依赖**: 无
- **推荐用法**: 用于执行工作流

##### 停止工作流任务
- **路径**: `/api/workflows/tasks/<string:task_id>/stop`
- **方法**: POST
- **用途**: 停止工作流任务
- **依赖**: 无
- **推荐用法**: 用于停止长时间运行的工作流任务

#### 2.8.2 认证 Web API

##### 发送重置密码邮件
- **路径**: `/api/forgot-password`
- **方法**: POST
- **用途**: 发送重置密码邮件
- **依赖**: 无
- **推荐用法**: 用于请求密码重置

##### 验证重置密码令牌
- **路径**: `/api/forgot-password/validity`
- **方法**: POST
- **用途**: 验证重置密码令牌
- **依赖**: 无
- **推荐用法**: 用于验证密码重置令牌的有效性

##### 重置密码
- **路径**: `/api/forgot-password/resets`
- **方法**: POST
- **用途**: 重置密码
- **依赖**: 无
- **推荐用法**: 用于使用重置令牌更新密码

##### 用户登录
- **路径**: `/api/login`
- **方法**: POST
- **用途**: 用户登录
- **依赖**: 无
- **推荐用法**: 用于用户登录系统

##### 检查登录状态
- **路径**: `/api/login/status`
- **方法**: GET
- **用途**: 检查登录状态
- **依赖**: 无
- **推荐用法**: 用于检查当前用户的登录状态

##### 用户登出
- **路径**: `/api/logout`
- **方法**: POST
- **用途**: 用户登出
- **依赖**: 无
- **推荐用法**: 用于用户退出系统

##### 发送邮件验证码
- **路径**: `/api/email-code-login`
- **方法**: POST
- **用途**: 发送邮件验证码登录邮件
- **依赖**: 无
- **推荐用法**: 用于发送邮件验证码

##### 验证邮件验证码
- **路径**: `/api/email-code-login/validity`
- **方法**: POST
- **用途**: 验证邮件验证码登录
- **依赖**: 无
- **推荐用法**: 用于验证邮件验证码并登录

#### 2.8.3 消息 Web API

##### 获取消息列表
- **路径**: `/api/messages`
- **方法**: GET
- **用途**: 获取消息列表
- **依赖**: 无
- **推荐用法**: 用于查看消息历史

##### 提交消息反馈
- **路径**: `/api/messages/<uuid:message_id>/feedbacks`
- **方法**: POST
- **用途**: 提交消息反馈
- **依赖**: 无
- **推荐用法**: 用于对消息提交反馈

##### 获取相似消息
- **路径**: `/api/messages/<uuid:message_id>/more-like-this`
- **方法**: GET
- **用途**: 获取相似消息
- **依赖**: 无
- **推荐用法**: 用于获取与当前消息相似的其他消息

##### 获取推荐问题
- **路径**: `/api/messages/<uuid:message_id>/suggested-questions`
- **方法**: GET
- **用途**: 获取推荐问题
- **依赖**: 无
- **推荐用法**: 用于获取基于当前消息的推荐问题

##### 获取Passport信息
- **路径**: `/api/passport`
- **方法**: GET
- **用途**: 获取Passport信息
- **依赖**: 无
- **推荐用法**: 用于获取Passport认证信息

##### 获取远程文件
- **路径**: `/api/remote-files/<path:url>`
- **方法**: GET
- **用途**: 获取远程文件
- **依赖**: 无
- **推荐用法**: 用于获取远程文件内容

##### 上传远程文件
- **路径**: `/api/remote-files/upload`
- **方法**: POST
- **用途**: 上传远程文件
- **依赖**: 无
- **推荐用法**: 用于上传文件到远程存储

##### 获取保存的消息
- **路径**: `/api/saved-messages`
- **方法**: GET
- **用途**: 获取保存的消息
- **依赖**: 无
- **推荐用法**: 用于查看用户保存的消息

##### 获取保存的消息详情
- **路径**: `/api/saved-messages/<uuid:message_id>`
- **方法**: GET
- **用途**: 获取保存的消息详情
- **依赖**: 无
- **推荐用法**: 用于查看特定保存消息的详细信息

### 2.11 触发器 API

#### 插件触发器
- **路径**: `/trigger/plugin/<string:endpoint_id>`
- **方法**: GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS
- **用途**: 插件触发器端点
- **依赖**: 无
- **推荐用法**: 用于插件触发工作流

#### Webhook触发器
- **路径**: `/trigger/webhook/<string:webhook_id>`
- **方法**: GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS
- **用途**: Webhook触发器端点
- **依赖**: 无
- **推荐用法**: 用于通过Webhook触发工作流

#### Webhook调试
- **路径**: `/trigger/webhook-debug/<string:webhook_id>`
- **方法**: GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS
- **用途**: Webhook调试端点
- **依赖**: 无
- **推荐用法**: 用于调试Webhook触发器

### 2.12 其他 API

#### 2.12.1 文件 API

##### 获取文件预览
- **路径**: `/files/image-preview`
- **方法**: GET
- **用途**: 获取文件预览
- **依赖**: 无
- **推荐用法**: 用于获取文件的预览信息

##### 工具文件操作
- **路径**: `/files/tool-files`
- **方法**: POST
- **用途**: 工具文件操作
- **依赖**: 无
- **推荐用法**: 用于工具相关的文件操作

##### 文件上传
- **路径**: `/files/upload`
- **方法**: POST
- **用途**: 文件上传
- **依赖**: 无
- **推荐用法**: 用于通用文件上传

#### 2.12.2 MCP API

##### MCP端点
- **路径**: `/mcp`
- **方法**: POST
- **用途**: MCP接口
- **依赖**: 无
- **推荐用法**: 用于MCP（模型调用协议）相关操作

#### 2.12.3 内部 API

##### 插件内部API
- **路径**: `/inner-api/plugin`
- **方法**: POST
- **用途**: 插件内部API
- **依赖**: 内部认证
- **推荐用法**: 用于插件内部通信

##### 工作空间内部API
- **路径**: `/inner-api/workspace`
- **方法**: POST
- **用途**: 工作空间内部API
- **依赖**: 内部认证
- **推荐用法**: 用于工作空间内部通信

##### 邮件内部API
- **路径**: `/inner-api/mail`
- **方法**: POST
- **用途**: 邮件内部API
- **依赖**: 内部认证
- **推荐用法**: 用于发送邮件通知

### 2.13 控制台管理 API

#### 2.13.1 管理员 API

##### 插入探索应用
- **路径**: `/console/api/admin/insert-explore-apps`
- **方法**: POST
- **用途**: 插入探索应用
- **依赖**: 登录状态、管理员权限
- **推荐用法**: 用于管理员插入探索应用

##### 插入单个探索应用
- **路径**: `/console/api/admin/insert-explore-apps/<uuid:app_id>`
- **方法**: POST
- **用途**: 插入单个探索应用
- **依赖**: 登录状态、管理员权限
- **推荐用法**: 用于管理员插入单个探索应用

#### 2.11.2 API密钥管理 API

##### 获取应用API密钥
- **路径**: `/console/api/apps/<uuid:resource_id>/api-keys`
- **方法**: GET
- **用途**: 获取应用API密钥
- **依赖**: 登录状态
- **推荐用法**: 用于获取应用的API密钥列表

##### 删除应用API密钥
- **路径**: `/console/api/apps/<uuid:resource_id>/api-keys/<uuid:api_key_id>`
- **方法**: DELETE
- **用途**: 删除应用API密钥
- **依赖**: 登录状态
- **推荐用法**: 用于删除应用的API密钥

##### 获取数据集API密钥
- **路径**: `/console/api/datasets/<uuid:resource_id>/api-keys`
- **方法**: GET
- **用途**: 获取数据集API密钥
- **依赖**: 登录状态
- **推荐用法**: 用于获取数据集的API密钥列表

##### 删除数据集API密钥
- **路径**: `/console/api/datasets/<uuid:resource_id>/api-keys/<uuid:api_key_id>`
- **方法**: DELETE
- **用途**: 删除数据集API密钥
- **依赖**: 登录状态
- **推荐用法**: 用于删除数据集的API密钥

#### 2.11.3 高级提示模板 API

##### 获取提示模板
- **路径**: `/console/api/app/prompt-templates`
- **方法**: GET
- **用途**: 获取提示模板
- **依赖**: 登录状态
- **推荐用法**: 用于获取高级提示模板

#### 2.11.4 注解管理 API

##### 注解回复
- **路径**: `/console/api/apps/<uuid:app_id>/annotation-reply/<string:action>`
- **方法**: POST
- **用途**: 注解回复
- **依赖**: 登录状态
- **推荐用法**: 用于处理注解回复

##### 获取注解设置
- **路径**: `/console/api/apps/<uuid:app_id>/annotation-setting`
- **方法**: GET
- **用途**: 获取注解设置
- **依赖**: 登录状态
- **推荐用法**: 用于获取注解设置

##### 更新注解设置
- **路径**: `/console/api/apps/<uuid:app_id>/annotation-settings/<uuid:annotation_setting_id>`
- **方法**: PUT
- **用途**: 更新注解设置
- **依赖**: 登录状态
- **推荐用法**: 用于更新注解设置

##### 获取注解回复状态
- **路径**: `/console/api/apps/<uuid:app_id>/annotation-reply/<string:action>/status/<uuid:job_id>`
- **方法**: GET
- **用途**: 获取注解回复状态
- **依赖**: 登录状态
- **推荐用法**: 用于查询注解回复的状态

##### 获取注解列表
- **路径**: `/console/api/apps/<uuid:app_id>/annotations`
- **方法**: GET
- **用途**: 获取注解列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看注解列表

##### 导出注解
- **路径**: `/console/api/apps/<uuid:app_id>/annotations/export`
- **方法**: POST
- **用途**: 导出注解
- **依赖**: 登录状态
- **推荐用法**: 用于导出注解数据

##### 获取注解详情
- **路径**: `/console/api/apps/<uuid:app_id>/annotations/<uuid:annotation_id>`
- **方法**: GET
- **用途**: 获取注解详情
- **依赖**: 登录状态
- **推荐用法**: 用于查看特定注解的详细信息

##### 批量导入注解
- **路径**: `/console/api/apps/<uuid:app_id>/annotations/batch-import`
- **方法**: POST
- **用途**: 批量导入注解
- **依赖**: 登录状态
- **推荐用法**: 用于批量导入注解数据

##### 获取批量导入状态
- **路径**: `/console/api/apps/<uuid:app_id>/annotations/batch-import-status/<uuid:job_id>`
- **方法**: GET
- **用途**: 获取批量导入状态
- **依赖**: 登录状态
- **推荐用法**: 用于查询批量导入注解的状态

##### 获取注解命中历史
- **路径**: `/console/api/apps/<uuid:app_id>/annotations/<uuid:annotation_id>/hit-histories`
- **方法**: GET
- **用途**: 获取注解命中历史
- **依赖**: 登录状态
- **推荐用法**: 用于查看注解的命中历史

#### 2.11.5 应用导入导出 API

##### 导入应用
- **路径**: `/console/api/apps/imports`
- **方法**: POST
- **用途**: 导入应用
- **依赖**: 登录状态
- **推荐用法**: 用于导入应用配置

##### 确认导入应用
- **路径**: `/console/api/apps/imports/<string:import_id>/confirm`
- **方法**: POST
- **用途**: 确认导入应用
- **依赖**: 登录状态
- **推荐用法**: 用于确认应用导入

##### 检查导入依赖
- **路径**: `/console/api/apps/imports/<string:app_id>/check-dependencies`
- **方法**: GET
- **用途**: 检查导入依赖
- **依赖**: 登录状态
- **推荐用法**: 用于检查应用导入的依赖关系

#### 2.11.6 工作流运行管理 API

##### 获取高级聊天工作流运行列表
- **路径**: `/console/api/apps/<uuid:app_id>/advanced-chat/workflow-runs`
- **方法**: GET
- **用途**: 获取高级聊天工作流运行列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看高级聊天工作流的运行记录

##### 获取高级聊天工作流运行计数
- **路径**: `/console/api/apps/<uuid:app_id>/advanced-chat/workflow-runs/count`
- **方法**: GET
- **用途**: 获取高级聊天工作流运行计数
- **依赖**: 登录状态
- **推荐用法**: 用于获取高级聊天工作流的运行统计

##### 获取工作流运行列表
- **路径**: `/console/api/apps/<uuid:app_id>/workflow-runs`
- **方法**: GET
- **用途**: 获取工作流运行列表
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流的运行记录

##### 获取工作流运行计数
- **路径**: `/console/api/apps/<uuid:app_id>/workflow-runs/count`
- **方法**: GET
- **用途**: 获取工作流运行计数
- **依赖**: 登录状态
- **推荐用法**: 用于获取工作流的运行统计

##### 获取工作流运行详情
- **路径**: `/console/api/apps/<uuid:app_id>/workflow-runs/<uuid:run_id>`
- **方法**: GET
- **用途**: 获取工作流运行详情
- **依赖**: 登录状态
- **推荐用法**: 用于查看特定工作流运行的详细信息

##### 获取工作流运行节点执行
- **路径**: `/console/api/apps/<uuid:app_id>/workflow-runs/<uuid:run_id>/node-executions`
- **方法**: GET
- **用途**: 获取工作流运行节点执行
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流运行中节点的执行情况

#### 2.11.7 工作流变量管理 API

##### 获取工作流草稿变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/variables`
- **方法**: GET
- **用途**: 获取工作流草稿变量
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流草稿的变量配置

##### 获取工作流节点变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/nodes/<string:node_id>/variables`
- **方法**: GET
- **用途**: 获取工作流节点变量
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流节点的变量配置

##### 更新工作流变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/variables/<uuid:variable_id>`
- **方法**: PUT
- **用途**: 更新工作流变量
- **依赖**: 登录状态
- **推荐用法**: 用于更新工作流变量

##### 重置工作流变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/variables/<uuid:variable_id>/reset`
- **方法**: POST
- **用途**: 重置工作流变量
- **依赖**: 登录状态
- **推荐用法**: 用于重置工作流变量

##### 获取工作流会话变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/conversation-variables`
- **方法**: GET
- **用途**: 获取工作流会话变量
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流的会话变量

##### 获取工作流系统变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/system-variables`
- **方法**: GET
- **用途**: 获取工作流系统变量
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流的系统变量

##### 获取工作流环境变量
- **路径**: `/console/api/apps/<uuid:app_id>/workflows/draft/environment-variables`
- **方法**: GET
- **用途**: 获取工作流环境变量
- **依赖**: 登录状态
- **推荐用法**: 用于查看工作流的环境变量

## 3. 关键 API 详细分析

### 3.1 工作流执行 API

**路径**: `/console/api/apps/{app_id}/advanced-chat/workflows/draft/run`

**方法**: POST

**请求体格式**:
```json
{
  "query": "用户输入的查询内容",
  "inputs": {
    "input1": "值1",
    "input2": "值2"
  },
  "stream": true,
  "user": "user_id"
}
```

**响应格式**:
- 当 `stream=true` 时，返回 SSE (Server-Sent Events) 流，包含执行过程中的实时数据
- 当 `stream=false` 时，返回完整的执行结果 JSON

**错误处理**:
- 404 Not Found: 应用或工作流不存在
- 401 Unauthorized: 未登录或权限不足
- 415 Unsupported Media Type: 请求体格式错误
- 500 Internal Server Error: 服务器内部错误

### 3.2 应用管理 API

**路径**: `/console/api/apps`

**方法**: POST

**请求体格式**:
```json
{
  "name": "应用名称",
  "mode": "chat",
  "description": "应用描述"
}
```

**响应格式**:
```json
{
  "id": "app_id",
  "name": "应用名称",
  "mode": "chat",
  "description": "应用描述",
  "created_at": "2025-01-01T00:00:00Z"
}
```

### 3.3 工具调用 API

**路径**: `/console/api/tools/{tool_id}/call`

**方法**: POST

**请求体格式**:
```json
{
  "parameters": {
    "param1": "值1",
    "param2": "值2"
  },
  "execution_id": "执行实例ID",
  "user": "user_id"
}
```

**响应格式**:
```json
{
  "call_id": "工具调用ID",
  "status": "success",
  "result": {
    "output1": "结果1",
    "output2": "结果2"
  },
  "execution_time": 1000
}
```

**错误处理**:
- 404 Not Found: 工具不存在
- 401 Unauthorized: 未登录或权限不足
- 400 Bad Request: 请求参数错误
- 500 Internal Server Error: 服务器内部错误

### 3.4 认证 API

**路径**: `/console/api/login`

**方法**: POST

**请求体格式**:
```json
{
  "email": "user@example.com",
  "password": "password123"
}
```

**响应格式**:
```json
{
  "access_token": "jwt_token",
  "refresh_token": "refresh_token",
  "user": {
    "id": "user_id",
    "name": "用户名",
    "email": "user@example.com"
  }
}
```

**错误处理**:
- 400 Bad Request: 邮箱或密码错误
- 500 Internal Server Error: 服务器内部错误

### 3.5 工作空间管理 API

**路径**: `/console/api/workspaces/current`

**方法**: POST

**响应格式**:
```json
{
  "id": "workspace_id",
  "name": "工作空间名称",
  "custom_config": {
    "webapp_logo": "logo_url",
    "webapp_title": "工作空间标题"
  }
}
```

**错误处理**:
- 401 Unauthorized: 未登录或权限不足
- 500 Internal Server Error: 服务器内部错误

## 4. 工程问题解答

### 4.1 用户系统问题

**问**: 如何处理 Dify 工作流执行与用户系统的绑定？

**答**: 
- 使用 `user_id` 字段将执行操作与具体用户关联
- 在前端请求中携带用户标识，后端通过认证中间件验证并传递给 DIFY API
- 建议使用 JWT Token 进行用户认证，确保安全性

### 4.2 长期登录机制

**问**: 如何实现长期登录状态管理？

**答**: 
- 结合使用 Cookie 和 JWT Token
- 设置合理的 Token 过期时间（如 7 天）
- 实现 Token 刷新机制，在 Token 过期前自动刷新
- 前端定期检查登录状态，确保用户体验

### 4.3 执行绑定问题

**问**: Execution 与 User ID 和 App ID 的绑定关系是怎样的？

**答**: 
- 每个 Execution 必须关联一个 User ID 和一个 App ID
- User ID 用于权限验证和操作审计
- App ID 用于确定执行的上下文环境
- 建议在后端统一管理这些关联关系，避免前端直接传递敏感信息

### 4.4 UI-only API

**问**: 哪些 API 是纯 UI 调用，不适合在后端调用？

**答**: 
- 大部分控制台 API 都可以在后端调用
- 建议避免在后端调用涉及用户交互的 API（如验证码、登录页面渲染等）
- 所有数据操作类 API 都适合在后端封装调用

### 4.5 核心能力 API

**问**: 哪些 API 是 DIFY 的核心能力，应该优先封装？

**答**: 
- 工作流执行 API（Draft/Released）
- 应用管理 API
- 聊天消息 API
- 用户信息和权限 API
- 工具调用 API

## 5. 二次开发建议

### 5.1 基于 Agent 执行引擎的开发

- **核心原则**: 以工作流执行为中心，构建灵活的实训系统
- **架构设计**: 采用分层架构，将 DIFY API 封装为服务层，上层构建实训业务逻辑
- **数据模型**: 设计合理的数据模型关联 Execution、User、Task 等实体

### 5.2 工程决策

- **认证机制**: 采用 JWT Token + Cookie 结合的方式，确保安全性和用户体验
- **客户端选择**: 使用 FeignClient 统一封装 DIFY API 调用，确保代码结构一致性
- **日志追踪**: 实现完整的日志体系，便于问题排查和性能监控

### 5.3 架构设计

- **微服务架构**: 考虑将实训系统拆分为多个微服务，便于扩展和维护
- **事件驱动**: 使用事件驱动架构处理工作流执行结果，提高系统响应性
- **缓存策略**: 对频繁访问的数据（如用户信息、应用列表）进行缓存，提高系统性能

### 5.4 关键技术点

- **SSE 处理**: 实现高效的 SSE 流处理机制，确保实时响应
- **错误重试**: 设计合理的错误重试机制，提高系统可靠性
- **限流策略**: 实现限流机制，防止系统过载
- **数据一致性**: 确保分布式环境下的数据一致性

## 6. 前端集成建议

### 6.1 组件设计

- 采用模块化设计，将不同功能封装为独立组件
- 实现响应式布局，适配不同设备尺寸
- 设计清晰的状态管理机制，管理登录状态、执行状态等

### 6.2 API 调用

- 使用统一的 API 封装，处理认证、错误等通用逻辑
- 实现请求拦截器和响应拦截器，统一处理请求头和响应数据
- 对长时间运行的请求实现超时处理和取消机制

### 6.3 流式响应处理

- 使用 `fetch` API 结合 `ReadableStream` 处理 SSE 流
- 实现实时更新的 UI 组件，展示执行过程
- 设计优雅的加载状态和错误提示

## 7. 安全最佳实践

- 永远不要在前端暴露敏感信息（如 API Key、Secret）
- 实现严格的权限验证，确保用户只能访问授权的资源
- 对所有 API 请求进行签名验证，防止篡改
- 定期更新依赖库，修复安全漏洞
- 实现完善的日志审计，记录所有关键操作

## 8. 总结

DIFY 提供了丰富的内部 API，支持基于其进行二次开发。通过合理的 API 封装和架构设计，可以构建出功能强大、性能优良的教学实训系统。建议开发团队重点关注工作流执行、应用管理和用户系统集成等核心功能，采用分层架构和微服务设计，确保系统的可扩展性和可维护性。

在开发过程中，应遵循安全最佳实践，确保用户数据和系统安全。同时，注重用户体验设计，提供直观、高效的操作界面，提高实训系统的易用性。

通过深入理解 DIFY 的 API 设计和架构原理，可以充分利用 DIFY 的强大功能，快速构建出高质量的教学实训系统，为用户提供优质的学习体验。