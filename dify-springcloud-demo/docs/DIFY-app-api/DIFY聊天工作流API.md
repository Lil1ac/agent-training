> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

对话消息
# 发送对话消息

> 创建会话消息。

## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /chat-messages
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /chat-messages:
    post:
      tags:
        - 对话消息
      summary: 发送对话消息
      description: 创建会话消息。
      operationId: sendChatMessageCn
      requestBody:
        description: 发送对话消息的请求体。
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/ChatRequestCn'
            examples:
              streaming_with_file:
                summary: 包含文件和自定义输入的流式请求示例
                value:
                  inputs:
                    name: dify
                  query: iPhone 13 Pro Max 的规格是什么？
                  response_mode: streaming
                  conversation_id: 101b4c97-fc2e-463c-90b1-5261a4cdcafb
                  user: abc-123
                  files:
                    - type: image
                      transfer_method: remote_url
                      url: https://cloud.dify.ai/logo/logo-site.png
      responses:
        '200':
          description: >-
            请求成功。响应的内容类型和结构取决于请求中的 `response_mode` 参数。

            - 当 `response_mode` 为 `blocking` 时，返回 `application/json` 格式的
            `ChatCompletionResponseCn` 对象。

            - 当 `response_mode` 为 `streaming` 时，返回 `text/event-stream` 格式的
            `ChunkChatEventCn` 对象流式序列。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ChatCompletionResponseCn'
            text/event-stream:
              schema:
                type: string
                description: >-
                  SSE 事件流。每个事件以 'data: ' 开头，以 '\n\n' 结尾。具体结构请参见
                  `ChunkChatEventCn`。
        '400':
          $ref: '#/components/responses/BadRequestGenericCn'
        '404':
          $ref: '#/components/responses/ConversationNotFoundCn'
        '500':
          $ref: '#/components/responses/InternalServerErrorCn'
components:
  schemas:
    ChatRequestCn:
      type: object
      required:
        - query
        - user
      properties:
        query:
          type: string
          description: 用户输入/提问内容。
        inputs:
          type: object
          description: 允许传入 App 定义的各变量值。如果变量是文件类型，请指定一个 InputFileObjectCn 对象。
          additionalProperties:
            oneOf:
              - type: string
              - type: number
              - type: boolean
              - $ref: '#/components/schemas/InputFileObjectCn'
          default: {}
        response_mode:
          type: string
          enum:
            - streaming
            - blocking
          default: streaming
          description: 响应模式。streaming (推荐) 基于 SSE；blocking 等待执行完毕后返回 (Cloudflare 100秒超时限制)。
        user:
          type: string
          description: >-
            用户标识，应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过 API 创建的对话与
            WebApp 界面中创建的对话是相互隔离的。
        conversation_id:
          type: string
          format: uuid
          description: （选填）会话 ID，用于继续之前的对话。
        files:
          type: array
          items:
            $ref: '#/components/schemas/InputFileObjectCn'
          description: （选填）文件列表，仅当模型支持 Vision 能力时可用。
        auto_generate_name:
          type: boolean
          default: true
          description: （选填）自动生成会话标题，默认 true。
    ChatCompletionResponseCn:
      type: object
      description: 阻塞模式下的完整 App 结果。
      properties:
        event:
          type: string
          example: message
          description: 事件类型，固定为 `message`。
        task_id:
          type: string
          format: uuid
          description: 任务 ID。
        id:
          type: string
          format: uuid
          description: 唯一ID。
        message_id:
          type: string
          format: uuid
          description: 消息唯一 ID。
        conversation_id:
          type: string
          format: uuid
          description: 会话 ID。
        mode:
          type: string
          example: chat
          description: App 模式，固定为 `chat`。
        answer:
          type: string
          description: 完整回复内容。
        metadata:
          $ref: '#/components/schemas/ResponseMetadataCn'
        created_at:
          type: integer
          format: int64
          description: 消息创建时间戳。
    InputFileObjectCn:
      type: object
      required:
        - type
        - transfer_method
      properties:
        type:
          type: string
          enum:
            - document
            - image
            - audio
            - video
            - custom
          description: >-
            文件类型。document: TXT,MD,PDF等; image: JPG,PNG等; audio: MP3,WAV等; video:
            MP4,MOV等; custom: 其他。
        transfer_method:
          type: string
          enum:
            - remote_url
            - local_file
          description: 传递方式，remote_url 用于图片 URL / local_file 用于文件上传
        url:
          type: string
          format: url
          description: 图片地址（当传递方式为 remote_url 时）
        upload_file_id:
          type: string
          format: uuid
          description: 上传文件 ID，必须通过事先上传文件接口获得（当传递方式为 local_file 时）
      anyOf:
        - properties:
            transfer_method:
              enum:
                - remote_url
            url:
              type: string
              format: url
          required:
            - url
          not:
            required:
              - upload_file_id
        - properties:
            transfer_method:
              enum:
                - local_file
            upload_file_id:
              type: string
              format: uuid
          required:
            - upload_file_id
          not:
            required:
              - url
    ResponseMetadataCn:
      type: object
      description: 元数据。
      properties:
        usage:
          $ref: '#/components/schemas/UsageCn'
        retriever_resources:
          type: array
          items:
            $ref: '#/components/schemas/RetrieverResourceCn'
          description: 引用和归属分段列表。
    ErrorResponseCn:
      type: object
      description: 错误响应。
      properties:
        status:
          type: integer
          nullable: true
          description: HTTP 状态码。
        code:
          type: string
          nullable: true
          description: 错误码。
        message:
          type: string
          description: 错误消息。
    UsageCn:
      type: object
      description: 模型用量信息。
      properties:
        prompt_tokens:
          type: integer
        prompt_unit_price:
          type: string
        prompt_price_unit:
          type: string
        prompt_price:
          type: string
        completion_tokens:
          type: integer
        completion_unit_price:
          type: string
        completion_price_unit:
          type: string
        completion_price:
          type: string
        total_tokens:
          type: integer
        total_price:
          type: string
        currency:
          type: string
        latency:
          type: number
          format: double
    RetrieverResourceCn:
      type: object
      description: 引用和归属分段信息。
      properties:
        position:
          type: integer
        dataset_id:
          type: string
          format: uuid
        dataset_name:
          type: string
        document_id:
          type: string
          format: uuid
        document_name:
          type: string
        segment_id:
          type: string
          format: uuid
        score:
          type: number
          format: float
        content:
          type: string
  responses:
    BadRequestGenericCn:
      description: >-
        请求参数错误。可能原因：invalid_param, app_unavailable, provider_not_initialize,
        provider_quota_exceeded, model_currently_not_support,
        completion_request_error。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    ConversationNotFoundCn:
      description: 对话不存在。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    InternalServerErrorCn:
      description: 服务内部异常。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````
> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 停止响应

> 停止生成对话消息。仅支持流式模式。

## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /chat-messages/{task_id}/stop
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /chat-messages/{task_id}/stop:
    post:
      tags:
        - 对话消息
      summary: 停止响应
      description: 停止生成对话消息。仅支持流式模式。
      operationId: stopChatMessageGenerationCn
      parameters:
        - name: task_id
          in: path
          required: true
          description: 任务 ID，可在流式返回 Chunk 中获取。
          schema:
            type: string
            format: uuid
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required:
                - user
              properties:
                user:
                  type: string
                  description: >-
                    用户标识，必须和发送消息接口传入 user 保持一致。**重要说明**: Service API 不共享 WebApp
                    创建的对话。通过 API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      responses:
        '200':
          $ref: '#/components/responses/SuccessResultCn'
components:
  responses:
    SuccessResultCn:
      description: 操作成功。
      content:
        application/json:
          schema:
            type: object
            properties:
              result:
                type: string
                example: success
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

```

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取下一轮建议问题列表

> 获取当前消息的下一轮建议问题列表。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /messages/{message_id}/suggested
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /messages/{message_id}/suggested:
    get:
      tags:
        - 对话消息
      summary: 获取下一轮建议问题列表
      description: 获取当前消息的下一轮建议问题列表。
      operationId: getSuggestedQuestionsCn
      parameters:
        - name: message_id
          in: path
          required: true
          description: 消息 ID。
          schema:
            type: string
            format: uuid
        - $ref: '#/components/parameters/UserQueryParamCn'
      responses:
        '200':
          description: 成功获取建议问题列表。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/SuggestedQuestionsResponseCn'
components:
  parameters:
    UserQueryParamCn:
      name: user
      in: query
      required: true
      description: >-
        用户标识，由开发者定义规则，需保证用户标识在应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过
        API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      schema:
        type: string
  schemas:
    SuggestedQuestionsResponseCn:
      type: object
      properties:
        result:
          type: string
          example: success
        data:
          type: array
          items:
            type: string
          description: 建议问题列表。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````


> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取下一轮建议问题列表

> 获取当前消息的下一轮建议问题列表。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /messages/{message_id}/suggested
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /messages/{message_id}/suggested:
    get:
      tags:
        - 对话消息
      summary: 获取下一轮建议问题列表
      description: 获取当前消息的下一轮建议问题列表。
      operationId: getSuggestedQuestionsCn
      parameters:
        - name: message_id
          in: path
          required: true
          description: 消息 ID。
          schema:
            type: string
            format: uuid
        - $ref: '#/components/parameters/UserQueryParamCn'
      responses:
        '200':
          description: 成功获取建议问题列表。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/SuggestedQuestionsResponseCn'
components:
  parameters:
    UserQueryParamCn:
      name: user
      in: query
      required: true
      description: >-
        用户标识，由开发者定义规则，需保证用户标识在应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过
        API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      schema:
        type: string
  schemas:
    SuggestedQuestionsResponseCn:
      type: object
      properties:
        result:
          type: string
          example: success
        data:
          type: array
          items:
            type: string
          description: 建议问题列表。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````
> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 上传文件

> 上传文件并在发送消息时使用，可实现图文多模态理解。支持你的应用程序所支持的所有格式。上传的文件仅供当前终端用户使用。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /files/upload
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /files/upload:
    post:
      tags:
        - 文件操作
      summary: 上传文件
      description: 上传文件并在发送消息时使用，可实现图文多模态理解。支持你的应用程序所支持的所有格式。上传的文件仅供当前终端用户使用。
      operationId: uploadFileCn
      requestBody:
        description: 文件上传请求。需使用 `multipart/form-data` 进行请求。
        required: true
        content:
          multipart/form-data:
            schema:
              type: object
              required:
                - file
                - user
              properties:
                file:
                  type: string
                  format: binary
                  description: 要上传的文件。
                user:
                  type: string
                  description: >-
                    用户标识，必须和发送消息接口传入 user 保持一致。**重要说明**: Service API 不共享 WebApp
                    创建的对话。通过 API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      responses:
        '200':
          description: 文件上传成功。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/FileUploadResponseCn'
        '201':
          description: 文件创建成功 (备选成功状态码)。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/FileUploadResponseCn'
        '400':
          $ref: '#/components/responses/BadRequestFileCn'
        '413':
          $ref: '#/components/responses/FileTooLargeCn'
        '415':
          $ref: '#/components/responses/UnsupportedFileTypeFileCn'
        '500':
          $ref: '#/components/responses/InternalServerErrorCn'
        '503':
          $ref: '#/components/responses/S3ErrorFileCn'
components:
  schemas:
    FileUploadResponseCn:
      type: object
      description: 文件上传成功后的响应。
      properties:
        id:
          type: string
          format: uuid
          description: ID。
        name:
          type: string
          description: 文件名。
        size:
          type: integer
          description: 文件大小 (byte)。
        extension:
          type: string
          description: 文件后缀。
        mime_type:
          type: string
          description: 文件 mime-type。
        created_by:
          type: string
          format: uuid
          description: 上传人 ID (应为 uuid，示例中为 int，已修正)。
        created_at:
          type: integer
          format: int64
          description: 上传时间。
    ErrorResponseCn:
      type: object
      description: 错误响应。
      properties:
        status:
          type: integer
          nullable: true
          description: HTTP 状态码。
        code:
          type: string
          nullable: true
          description: 错误码。
        message:
          type: string
          description: 错误消息。
  responses:
    BadRequestFileCn:
      description: >-
        文件操作请求错误。可能原因：no_file_uploaded, too_many_files, unsupported_preview,
        unsupported_estimate。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    FileTooLargeCn:
      description: 文件太大 (file_too_large)。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    UnsupportedFileTypeFileCn:
      description: 不支持的文件类型 (unsupported_file_type)。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    InternalServerErrorCn:
      description: 服务内部异常。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
    S3ErrorFileCn:
      description: >-
        S3 存储服务错误。可能原因：s3_connection_failed, s3_permission_denied,
        s3_file_too_large。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 文件预览

> 预览或下载已上传的文件。此端点允许你访问之前通过文件上传API上传的文件。文件只能在所属的应用程序消息内访问。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /files/{file_id}/preview
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /files/{file_id}/preview:
    get:
      tags:
        - 文件操作
      summary: 文件预览
      description: 预览或下载已上传的文件。此端点允许你访问之前通过文件上传API上传的文件。文件只能在所属的应用程序消息内访问。
      operationId: previewChatFlowFileCn
      parameters:
        - name: file_id
          in: path
          required: true
          description: 要预览的文件的唯一标识符，从文件上传API响应中获取。
          schema:
            type: string
            format: uuid
        - name: as_attachment
          in: query
          required: false
          description: 是否强制作为附件下载文件。默认为`false`（在浏览器中预览）。
          schema:
            type: boolean
            default: false
      responses:
        '200':
          description: 文件内容成功返回。根据文件类型和请求参数设置响应头。
          content:
            image/png:
              schema:
                type: string
                format: binary
            image/jpeg:
              schema:
                type: string
                format: binary
            image/webp:
              schema:
                type: string
                format: binary
            image/gif:
              schema:
                type: string
                format: binary
            application/octet-stream:
              schema:
                type: string
                format: binary
          headers:
            Content-Type:
              description: 文件的MIME类型
              schema:
                type: string
            Content-Length:
              description: 文件大小（字节）（如果可用）
              schema:
                type: integer
            Content-Disposition:
              description: 如果as_attachment=true，则设置为'attachment'
              schema:
                type: string
            Cache-Control:
              description: 用于性能的缓存头
              schema:
                type: string
                example: public, max-age=3600
            Accept-Ranges:
              description: 对于音频/视频文件设置为'bytes'
              schema:
                type: string
                example: bytes
        '400':
          description: |-
            错误请求。可能的错误代码:
            - `invalid_param`: 异常参数输入。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ErrorResponseCn'
        '403':
          description: |-
            禁止访问。可能的错误代码:
            - `file_access_denied`: 文件访问被拒绝或文件不属于当前应用程序。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ErrorResponseCn'
        '404':
          description: |-
            未找到。可能的错误代码:
            - `file_not_found`: 文件未找到或已被删除。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ErrorResponseCn'
        '500':
          description: 内部服务器错误。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ErrorResponseCn'
components:
  schemas:
    ErrorResponseCn:
      type: object
      description: 错误响应。
      properties:
        status:
          type: integer
          nullable: true
          description: HTTP 状态码。
        code:
          type: string
          nullable: true
          description: 错误码。
        message:
          type: string
          description: 错误消息。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 消息反馈（点赞）

> 消息终端用户反馈、点赞，方便应用开发者优化输出预期。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /messages/{message_id}/feedbacks
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /messages/{message_id}/feedbacks:
    post:
      tags:
        - 消息反馈
      summary: 消息反馈（点赞）
      description: 消息终端用户反馈、点赞，方便应用开发者优化输出预期。
      operationId: postMessageFeedbackCn
      parameters:
        - name: message_id
          in: path
          required: true
          description: 消息 ID。
          schema:
            type: string
            format: uuid
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/MessageFeedbackRequestCn'
      responses:
        '200':
          $ref: '#/components/responses/SuccessResultCn'
components:
  schemas:
    MessageFeedbackRequestCn:
      type: object
      required:
        - user
      properties:
        rating:
          type: string
          enum:
            - like
            - dislike
            - null
          nullable: true
          description: 点赞 'like', 点踩 'dislike', 撤销点赞 null。
        user:
          type: string
          description: 用户标识。
        content:
          type: string
          nullable: true
          description: 消息反馈的具体信息。
  responses:
    SuccessResultCn:
      description: 操作成功。
      content:
        application/json:
          schema:
            type: object
            properties:
              result:
                type: string
                example: success
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取APP的消息点赞和反馈

> 获取应用的终端用户反馈、点赞。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /app/feedbacks
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /app/feedbacks:
    get:
      tags:
        - 消息反馈
      summary: 获取APP的消息点赞和反馈
      description: 获取应用的终端用户反馈、点赞。
      operationId: getAppFeedbacksCn
      parameters:
        - $ref: '#/components/parameters/PageQueryParamCn'
        - $ref: '#/components/parameters/LimitQueryParamCn'
      responses:
        '200':
          description: 成功获取应用的反馈列表。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AppFeedbacksResponseCn'
components:
  parameters:
    PageQueryParamCn:
      name: page
      in: query
      description: 页码，（选填）默认值：1。
      schema:
        type: integer
        default: 1
    LimitQueryParamCn:
      name: limit
      in: query
      description: 每页数量，（选填）默认值：20。
      schema:
        type: integer
        default: 20
  schemas:
    AppFeedbacksResponseCn:
      type: object
      properties:
        data:
          type: array
          items:
            $ref: '#/components/schemas/FeedbackItemCn'
          description: 返回该APP的点赞、反馈列表。
    FeedbackItemCn:
      type: object
      properties:
        id:
          type: string
          format: uuid
        app_id:
          type: string
          format: uuid
        conversation_id:
          type: string
          format: uuid
        message_id:
          type: string
          format: uuid
        rating:
          type: string
          enum:
            - like
            - dislike
            - null
          nullable: true
        content:
          type: string
        from_source:
          type: string
        from_end_user_id:
          type: string
          format: uuid
        from_account_id:
          type: string
          format: uuid
          nullable: true
        created_at:
          type: string
          format: date-time
        updated_at:
          type: string
          format: date-time
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取会话历史消息

> 滚动加载形式返回历史聊天记录，第一页返回最新 `limit` 条，即倒序返回。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /messages
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /messages:
    get:
      tags:
        - 会话管理
      summary: 获取会话历史消息
      description: 滚动加载形式返回历史聊天记录，第一页返回最新 `limit` 条，即倒序返回。
      operationId: getConversationHistoryCn
      parameters:
        - $ref: '#/components/parameters/ConversationIdQueryParamCn'
        - $ref: '#/components/parameters/UserQueryParamCn'
        - name: first_id
          in: query
          description: 当前页第一条聊天记录的 ID，默认 null。
          schema:
            type: string
            format: uuid
            nullable: true
        - $ref: '#/components/parameters/LimitQueryParamDefault20Cn'
      responses:
        '200':
          description: 成功获取会话历史消息。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ConversationHistoryResponseCn'
components:
  parameters:
    ConversationIdQueryParamCn:
      name: conversation_id
      in: query
      required: true
      description: 会话 ID。
      schema:
        type: string
        format: uuid
    UserQueryParamCn:
      name: user
      in: query
      required: true
      description: >-
        用户标识，由开发者定义规则，需保证用户标识在应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过
        API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      schema:
        type: string
    LimitQueryParamDefault20Cn:
      name: limit
      in: query
      description: 一次请求返回多少条记录，默认 20 条。
      schema:
        type: integer
        default: 20
  schemas:
    ConversationHistoryResponseCn:
      type: object
      properties:
        limit:
          type: integer
          description: 返回条数。
        has_more:
          type: boolean
          description: 是否存在下一页。
        data:
          type: array
          items:
            $ref: '#/components/schemas/ConversationMessageItemCn'
          description: 消息列表。
    ConversationMessageItemCn:
      type: object
      description: 会话中的单条消息。
      properties:
        id:
          type: string
          format: uuid
          description: 消息 ID。
        conversation_id:
          type: string
          format: uuid
          description: 会话 ID。
        inputs:
          type: object
          additionalProperties: true
          description: 用户输入参数。
        query:
          type: string
          description: 用户输入/提问内容。
        answer:
          type: string
          description: 回答消息内容。
        message_files:
          type: array
          items:
            $ref: '#/components/schemas/MessageFileItemCn'
          description: 消息文件列表。
        feedback:
          type: object
          nullable: true
          properties:
            rating:
              type: string
              enum:
                - like
                - dislike
              description: 点赞 'like' / 点踩 'dislike'。
          description: 反馈信息。
        retriever_resources:
          type: array
          items:
            $ref: '#/components/schemas/RetrieverResourceCn'
          description: 引用和归属分段列表。
        created_at:
          type: integer
          format: int64
          description: 创建时间。
    MessageFileItemCn:
      type: object
      description: 消息中的文件项。
      properties:
        id:
          type: string
          format: uuid
          description: ID。
        type:
          type: string
          description: 文件类型，例如 'image'。
        url:
          type: string
          format: url
          description: 预览图片地址。
        belongs_to:
          type: string
          enum:
            - user
            - assistant
          description: 文件归属方。
    RetrieverResourceCn:
      type: object
      description: 引用和归属分段信息。
      properties:
        position:
          type: integer
        dataset_id:
          type: string
          format: uuid
        dataset_name:
          type: string
        document_id:
          type: string
          format: uuid
        document_name:
          type: string
        segment_id:
          type: string
          format: uuid
        score:
          type: number
          format: float
        content:
          type: string
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取会话列表

> 获取当前用户的会话列表，默认返回最近的 20 条。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /conversations
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /conversations:
    get:
      tags:
        - 会话管理
      summary: 获取会话列表
      description: 获取当前用户的会话列表，默认返回最近的 20 条。
      operationId: getConversationsListCn
      parameters:
        - $ref: '#/components/parameters/UserQueryParamCn'
        - $ref: '#/components/parameters/LastIdQueryParamCn'
        - $ref: '#/components/parameters/LimitQueryParamDefault20Max100Cn'
        - $ref: '#/components/parameters/SortByQueryParamCn'
      responses:
        '200':
          description: 成功获取会话列表。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ConversationsListResponseCn'
components:
  parameters:
    UserQueryParamCn:
      name: user
      in: query
      required: true
      description: >-
        用户标识，由开发者定义规则，需保证用户标识在应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过
        API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      schema:
        type: string
    LastIdQueryParamCn:
      name: last_id
      in: query
      description: （选填）当前页最后面一条记录的 ID，默认 null。
      schema:
        type: string
        format: uuid
        nullable: true
    LimitQueryParamDefault20Max100Cn:
      name: limit
      in: query
      description: 一次请求返回多少条记录，默认 20 条，最大 100 条，最小 1 条。
      schema:
        type: integer
        default: 20
        minimum: 1
        maximum: 100
    SortByQueryParamCn:
      name: sort_by
      in: query
      description: >-
        （选填）排序字段，默认 -updated_at (按更新时间倒序排列)。可选值：created_at, -created_at,
        updated_at, -updated_at。'-' 代表倒序。
      schema:
        type: string
        enum:
          - created_at
          - '-created_at'
          - updated_at
          - '-updated_at'
        default: '-updated_at'
  schemas:
    ConversationsListResponseCn:
      type: object
      properties:
        limit:
          type: integer
          description: 返回条数。
        has_more:
          type: boolean
        data:
          type: array
          items:
            $ref: '#/components/schemas/ConversationListItemCn'
          description: 会话列表。
    ConversationListItemCn:
      type: object
      description: 会话列表中的单项。
      properties:
        id:
          type: string
          format: uuid
          description: 会话 ID。
        name:
          type: string
          description: 会话名称。
        inputs:
          type: object
          additionalProperties: true
          description: 用户输入参数。
        status:
          type: string
          description: 会话状态。
        introduction:
          type: string
          nullable: true
          description: 开场白。
        created_at:
          type: integer
          format: int64
          description: 创建时间。
        updated_at:
          type: integer
          format: int64
          description: 更新时间。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 删除会话

> 删除一个指定的会话。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json delete /conversations/{conversation_id}
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /conversations/{conversation_id}:
    delete:
      tags:
        - 会话管理
      summary: 删除会话
      description: 删除一个指定的会话。
      operationId: deleteConversationCn
      parameters:
        - $ref: '#/components/parameters/ConversationIdPathParamCn'
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required:
                - user
              properties:
                user:
                  type: string
                  description: >-
                    用户标识。**重要说明**: Service API 不共享 WebApp 创建的对话。通过 API 创建的对话与
                    WebApp 界面中创建的对话是相互隔离的。
      responses:
        '204':
          description: 会话删除成功，无内容返回。
components:
  parameters:
    ConversationIdPathParamCn:
      name: conversation_id
      in: path
      required: true
      description: 会话 ID。
      schema:
        type: string
        format: uuid
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 会话重命名

> 对会话进行重命名。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /conversations/{conversation_id}/name
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /conversations/{conversation_id}/name:
    post:
      tags:
        - 会话管理
      summary: 会话重命名
      description: 对会话进行重命名。
      operationId: renameConversationCn
      parameters:
        - $ref: '#/components/parameters/ConversationIdPathParamCn'
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/ConversationRenameRequestCn'
      responses:
        '200':
          description: 会话重命名成功。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ConversationRenameResponseCn'
components:
  parameters:
    ConversationIdPathParamCn:
      name: conversation_id
      in: path
      required: true
      description: 会话 ID。
      schema:
        type: string
        format: uuid
  schemas:
    ConversationRenameRequestCn:
      type: object
      required:
        - user
      properties:
        name:
          type: string
          nullable: true
          description: （选填）名称，若 auto_generate 为 true 时可不传。
        auto_generate:
          type: boolean
          default: false
          description: （选填）自动生成标题，默认 false。
        user:
          type: string
          description: 用户标识。
    ConversationRenameResponseCn:
      $ref: '#/components/schemas/ConversationListItemCn'
    ConversationListItemCn:
      type: object
      description: 会话列表中的单项。
      properties:
        id:
          type: string
          format: uuid
          description: 会话 ID。
        name:
          type: string
          description: 会话名称。
        inputs:
          type: object
          additionalProperties: true
          description: 用户输入参数。
        status:
          type: string
          description: 会话状态。
        introduction:
          type: string
          nullable: true
          description: 开场白。
        created_at:
          type: integer
          format: int64
          description: 创建时间。
        updated_at:
          type: integer
          format: int64
          description: 更新时间。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取对话变量

> 从特定对话中检索变量。此端点对于提取对话过程中捕获的结构化数据非常有用。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /conversations/{conversation_id}/variables
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /conversations/{conversation_id}/variables:
    get:
      tags:
        - 会话管理
      summary: 获取对话变量
      description: 从特定对话中检索变量。此端点对于提取对话过程中捕获的结构化数据非常有用。
      operationId: getConversationVariablesCn
      parameters:
        - $ref: '#/components/parameters/ConversationIdPathParamCn'
        - $ref: '#/components/parameters/UserQueryParamCn'
        - $ref: '#/components/parameters/LastIdQueryParamCn'
        - $ref: '#/components/parameters/LimitQueryParamDefault20Max100Cn'
      responses:
        '200':
          description: 成功获取对话变量。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ConversationVariablesResponseCn'
        '404':
          $ref: '#/components/responses/ConversationNotFoundCn'
components:
  parameters:
    ConversationIdPathParamCn:
      name: conversation_id
      in: path
      required: true
      description: 会话 ID。
      schema:
        type: string
        format: uuid
    UserQueryParamCn:
      name: user
      in: query
      required: true
      description: >-
        用户标识，由开发者定义规则，需保证用户标识在应用内唯一。**重要说明**: Service API 不共享 WebApp 创建的对话。通过
        API 创建的对话与 WebApp 界面中创建的对话是相互隔离的。
      schema:
        type: string
    LastIdQueryParamCn:
      name: last_id
      in: query
      description: （选填）当前页最后面一条记录的 ID，默认 null。
      schema:
        type: string
        format: uuid
        nullable: true
    LimitQueryParamDefault20Max100Cn:
      name: limit
      in: query
      description: 一次请求返回多少条记录，默认 20 条，最大 100 条，最小 1 条。
      schema:
        type: integer
        default: 20
        minimum: 1
        maximum: 100
  schemas:
    ConversationVariablesResponseCn:
      type: object
      properties:
        limit:
          type: integer
          description: 每页项目数。
        has_more:
          type: boolean
          description: 是否有更多项目。
        data:
          type: array
          items:
            $ref: '#/components/schemas/ConversationVariableItemCn'
          description: 变量列表。
    ConversationVariableItemCn:
      type: object
      description: 对话中的变量项。
      properties:
        id:
          type: string
          format: uuid
          description: 变量ID。
        name:
          type: string
          description: 变量名称。
        value_type:
          type: string
          description: 变量类型 (string, number, boolean 等)。
        value:
          type: string
          description: 变量值。
        description:
          type: string
          nullable: true
          description: 变量描述。
        created_at:
          type: integer
          format: int64
          description: 创建时间戳。
        updated_at:
          type: integer
          format: int64
          description: 最后更新时间戳。
    ErrorResponseCn:
      type: object
      description: 错误响应。
      properties:
        status:
          type: integer
          nullable: true
          description: HTTP 状态码。
        code:
          type: string
          nullable: true
          description: 错误码。
        message:
          type: string
          description: 错误消息。
  responses:
    ConversationNotFoundCn:
      description: 对话不存在。
      content:
        application/json:
          schema:
            $ref: '#/components/schemas/ErrorResponseCn'
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 语音转文字

> 将语音文件转换为文字。支持格式：mp3, mp4, mpeg, mpga, m4a, wav, webm。文件大小限制：15MB。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /audio-to-text
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /audio-to-text:
    post:
      tags:
        - 语音与文字转换
      summary: 语音转文字
      description: 将语音文件转换为文字。支持格式：mp3, mp4, mpeg, mpga, m4a, wav, webm。文件大小限制：15MB。
      operationId: audioToTextCn
      requestBody:
        required: true
        content:
          multipart/form-data:
            schema:
              $ref: '#/components/schemas/AudioToTextRequestCn'
      responses:
        '200':
          description: 成功将语音转换为文字。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AudioToTextResponseCn'
components:
  schemas:
    AudioToTextRequestCn:
      type: object
      required:
        - file
        - user
      properties:
        file:
          type: string
          format: binary
          description: >-
            语音文件。支持格式：['mp3', 'mp4', 'mpeg', 'mpga', 'm4a', 'wav',
            'webm']。大小限制：15MB。
        user:
          type: string
          description: 用户标识。
    AudioToTextResponseCn:
      type: object
      properties:
        text:
          type: string
          description: 输出文字。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 文字转语音

> 将文字内容转换为语音。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json post /text-to-audio
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /text-to-audio:
    post:
      tags:
        - 语音与文字转换
      summary: 文字转语音
      description: 将文字内容转换为语音。
      operationId: textToAudioCn
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/TextToAudioJsonRequestCn'
      responses:
        '200':
          description: 成功生成语音文件。
          content:
            audio/wav:
              schema:
                type: string
                format: binary
            audio/mp3:
              schema:
                type: string
                format: binary
          headers:
            Content-Type:
              schema:
                type: string
                example: audio/wav
components:
  schemas:
    TextToAudioJsonRequestCn:
      type: object
      required:
        - user
      properties:
        message_id:
          type: string
          format: uuid
          description: 消息ID (优先)。
        text:
          type: string
          description: 语音生成内容。
        user:
          type: string
          description: 用户标识。
      description: 需要 `user`。提供 `message_id` 或 `text`。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取应用基本信息



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /info
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /info:
    get:
      tags:
        - 应用配置
      summary: 获取应用基本信息
      operationId: getAppInfoCn
      responses:
        '200':
          description: 应用基本信息。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AppInfoResponseCn'
components:
  schemas:
    AppInfoResponseCn:
      type: object
      description: 应用基本信息。
      properties:
        name:
          type: string
          description: 应用名称。
        description:
          type: string
          description: 应用描述。
        tags:
          type: array
          items:
            type: string
          description: 应用标签。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取应用参数

> 用于进入页面一开始，获取功能开关、输入参数名称、类型及默认值等使用。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /parameters
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /parameters:
    get:
      tags:
        - 应用配置
      summary: 获取应用参数
      description: 用于进入页面一开始，获取功能开关、输入参数名称、类型及默认值等使用。
      operationId: getAppParametersCn
      responses:
        '200':
          description: 应用参数信息。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ChatAppParametersResponseCn'
components:
  schemas:
    ChatAppParametersResponseCn:
      type: object
      description: 应用参数信息。
      properties:
        opening_statement:
          type: string
          description: 开场白。
        suggested_questions:
          type: array
          items:
            type: string
          description: 开场推荐问题列表。
        suggested_questions_after_answer:
          type: object
          properties:
            enabled:
              type: boolean
              description: 是否开启。
          description: 启用回答后给出推荐问题。
        speech_to_text:
          type: object
          properties:
            enabled:
              type: boolean
              description: 是否开启。
          description: 语音转文本。
        text_to_speech:
          type: object
          properties:
            enabled:
              type: boolean
              description: 是否开启。
            voice:
              type: string
              description: 语音类型。
            language:
              type: string
              description: 语言。
            autoPlay:
              type: string
              enum:
                - enabled
                - disabled
              description: 自动播放：enabled 开启, disabled 关闭。
          description: 文本转语音。
        retriever_resource:
          type: object
          properties:
            enabled:
              type: boolean
              description: 是否开启。
          description: 引用和归属。
        annotation_reply:
          type: object
          properties:
            enabled:
              type: boolean
              description: 是否开启。
          description: 标记回复。
        user_input_form:
          type: array
          items:
            $ref: '#/components/schemas/UserInputFormItemCn'
          description: 用户输入表单配置。
        file_upload:
          type: object
          properties:
            image:
              type: object
              properties:
                enabled:
                  type: boolean
                number_limits:
                  type: integer
                transfer_methods:
                  type: array
                  items:
                    type: string
                    enum:
                      - remote_url
                      - local_file
              description: 图片设置。支持 png, jpg, jpeg, webp, gif。
          description: 文件上传配置。
        system_parameters:
          type: object
          properties:
            file_size_limit:
              type: integer
              description: 文档上传大小限制 (MB)。
            image_file_size_limit:
              type: integer
              description: 图片文件上传大小限制 (MB)。
            audio_file_size_limit:
              type: integer
              description: 音频文件上传大小限制 (MB)。
            video_file_size_limit:
              type: integer
              description: 视频文件上传大小限制 (MB)。
          description: 系统参数。
    UserInputFormItemCn:
      type: object
      description: 用户输入表单中的控件项。
      oneOf:
        - $ref: '#/components/schemas/TextInputControlWrapperCn'
        - $ref: '#/components/schemas/ParagraphControlWrapperCn'
        - $ref: '#/components/schemas/SelectControlWrapperCn'
    TextInputControlWrapperCn:
      type: object
      properties:
        text-input:
          $ref: '#/components/schemas/TextInputControlCn'
      required:
        - text-input
    ParagraphControlWrapperCn:
      type: object
      properties:
        paragraph:
          $ref: '#/components/schemas/ParagraphControlCn'
      required:
        - paragraph
    SelectControlWrapperCn:
      type: object
      properties:
        select:
          $ref: '#/components/schemas/SelectControlCn'
      required:
        - select
    TextInputControlCn:
      type: object
      description: 文本输入控件。
      required:
        - label
        - variable
        - required
      properties:
        label:
          type: string
          description: 控件展示标签名。
        variable:
          type: string
          description: 控件 ID。
        required:
          type: boolean
          description: 是否必填。
        default:
          type: string
          nullable: true
          description: 默认值。
    ParagraphControlCn:
      type: object
      description: 段落文本输入控件。
      required:
        - label
        - variable
        - required
      properties:
        label:
          type: string
          description: 控件展示标签名。
        variable:
          type: string
          description: 控件 ID。
        required:
          type: boolean
          description: 是否必填。
        default:
          type: string
          nullable: true
          description: 默认值。
    SelectControlCn:
      type: object
      description: 下拉控件。
      required:
        - label
        - variable
        - required
        - options
      properties:
        label:
          type: string
          description: 控件展示标签名。
        variable:
          type: string
          description: 控件 ID。
        required:
          type: boolean
          description: 是否必填。
        default:
          type: string
          nullable: true
          description: 默认值。
        options:
          type: array
          items:
            type: string
          description: 选项值。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取应用Meta信息

> 用于获取工具 icon。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /meta
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /meta:
    get:
      tags:
        - 应用配置
      summary: 获取应用Meta信息
      description: 用于获取工具 icon。
      operationId: getAppMetaCn
      responses:
        '200':
          description: 成功获取应用 Meta 信息。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AppMetaResponseCn'
components:
  schemas:
    AppMetaResponseCn:
      type: object
      description: 应用 Meta 信息。
      properties:
        tool_icons:
          type: object
          additionalProperties:
            oneOf:
              - type: string
                format: url
                description: 图标 URL。
              - $ref: '#/components/schemas/ToolIconDetailCn'
          description: 工具图标，键为工具名称。
    ToolIconDetailCn:
      type: object
      description: 工具图标详情。
      properties:
        background:
          type: string
          description: hex 格式的背景色。
        content:
          type: string
          description: emoji。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取应用 WebApp 设置

> 用于获取应用的 WebApp 设置。



## OpenAPI

````yaml zh/api-reference/openapi_chatflow.json get /site
openapi: 3.0.1
info:
  title: 工作流编排对话型应用 API (Chatflow API)
  description: 对话应用支持会话持久化，可将之前的聊天记录作为上下文进行回答，可适用于聊天/客服 AI 等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 对话消息
    description: 与对话消息和交互相关的操作。
  - name: 文件操作
    description: 文件上传和预览相关的操作。
  - name: 消息反馈
    description: 用户对消息的反馈操作。
  - name: 会话管理
    description: 管理对话会话相关的操作。
  - name: 语音与文字转换
    description: 文本转语音和语音转文本操作。
  - name: 应用配置
    description: 获取应用设置和信息相关的操作。
  - name: 标注管理
    description: 管理用于直接回复的标注数据。
paths:
  /site:
    get:
      tags:
        - 应用配置
      summary: 获取应用 WebApp 设置
      description: 用于获取应用的 WebApp 设置。
      operationId: getWebAppSettingsCn
      responses:
        '200':
          description: WebApp 设置信息。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/WebAppSettingsResponseCn'
components:
  schemas:
    WebAppSettingsResponseCn:
      type: object
      description: 应用 WebApp 设置。
      properties:
        title:
          type: string
          description: WebApp 名称。
        chat_color_theme:
          type: string
          description: 聊天颜色主题, hex 格式。
        chat_color_theme_inverted:
          type: boolean
          description: 聊天颜色主题是否反转。
        icon_type:
          type: string
          enum:
            - emoji
            - image
          description: 图标类型。
        icon:
          type: string
          description: 图标内容 (emoji 或图片 URL)。
        icon_background:
          type: string
          description: hex 格式的背景色。
        icon_url:
          type: string
          format: url
          nullable: true
          description: 图标 URL。
        description:
          type: string
          description: 描述。
        copyright:
          type: string
          description: 版权信息。
        privacy_policy:
          type: string
          description: 隐私政策链接。
        custom_disclaimer:
          type: string
          description: 自定义免责声明。
        default_language:
          type: string
          description: 默认语言。
        show_workflow_steps:
          type: boolean
          description: 是否显示工作流详情。
        use_icon_as_answer_icon:
          type: boolean
          description: 是否使用 WebApp 图标替换聊天中的机器人图标。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 Authorization HTTP Header 中包含你的
        API-Key，格式为：Bearer {API_KEY}。强烈建议开发者把 API-Key 放在后端存储，而非客户端，以免泄露。

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 获取标注列表

> 获取应用的标注列表。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json get /apps/annotations
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotations:
    get:
      tags:
        - 标注管理
      summary: 获取标注列表
      description: 获取应用的标注列表。
      operationId: getAnnotationList
      parameters:
        - $ref: '#/components/parameters/PageQueryParam'
        - $ref: '#/components/parameters/LimitQueryParamAnnotation'
      responses:
        '200':
          description: 成功获取标注列表。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AnnotationListResponse'
components:
  parameters:
    PageQueryParam:
      name: page
      in: query
      description: （可选）分页页码，默认：1。
      schema:
        type: integer
        default: 1
    LimitQueryParamAnnotation:
      name: limit
      in: query
      description: 每页数量，默认 20，范围 1-100。
      schema:
        type: integer
        default: 20
        minimum: 1
        maximum: 100
  schemas:
    AnnotationListResponse:
      type: object
      description: 标注列表响应。
      properties:
        data:
          type: array
          items:
            $ref: '#/components/schemas/AnnotationItem'
        has_more:
          type: boolean
        limit:
          type: integer
        total:
          type: integer
        page:
          type: integer
    AnnotationItem:
      type: object
      description: 单个标注条目。
      properties:
        id:
          type: string
          format: uuid
        question:
          type: string
          description: 问题。
        answer:
          type: string
          description: 答案内容。
        hit_count:
          type: integer
          description: 命中次数。
        created_at:
          type: integer
          format: int64
          description: 创建时间戳。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 创建标注

> 创建一个新的标注。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json post /apps/annotations
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotations:
    post:
      tags:
        - 标注管理
      summary: 创建标注
      description: 创建一个新的标注。
      operationId: createAnnotation
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/CreateAnnotationRequest'
      responses:
        '200':
          description: 标注创建成功。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AnnotationItem'
        '201':
          description: 标注创建成功 (备选)。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AnnotationItem'
components:
  schemas:
    CreateAnnotationRequest:
      type: object
      required:
        - question
        - answer
      description: 创建标注请求体。
      properties:
        question:
          type: string
          description: 问题。
        answer:
          type: string
          description: 答案内容。
    AnnotationItem:
      type: object
      description: 单个标注条目。
      properties:
        id:
          type: string
          format: uuid
        question:
          type: string
          description: 问题。
        answer:
          type: string
          description: 答案内容。
        hit_count:
          type: integer
          description: 命中次数。
        created_at:
          type: integer
          format: int64
          description: 创建时间戳。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 更新标注

> 更新一个已存在的标注。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json put /apps/annotations/{annotation_id}
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotations/{annotation_id}:
    put:
      tags:
        - 标注管理
      summary: 更新标注
      description: 更新一个已存在的标注。
      operationId: updateAnnotation
      parameters:
        - $ref: '#/components/parameters/AnnotationIdPathParam'
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/UpdateAnnotationRequest'
      responses:
        '200':
          description: 标注更新成功。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AnnotationItem'
components:
  parameters:
    AnnotationIdPathParam:
      name: annotation_id
      in: path
      required: true
      description: 标注 ID。
      schema:
        type: string
        format: uuid
  schemas:
    UpdateAnnotationRequest:
      type: object
      required:
        - question
        - answer
      description: 更新标注请求体。
      properties:
        question:
          type: string
          description: 问题。
        answer:
          type: string
          description: 答案内容。
    AnnotationItem:
      type: object
      description: 单个标注条目。
      properties:
        id:
          type: string
          format: uuid
        question:
          type: string
          description: 问题。
        answer:
          type: string
          description: 答案内容。
        hit_count:
          type: integer
          description: 命中次数。
        created_at:
          type: integer
          format: int64
          description: 创建时间戳。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 删除标注

> 删除一个标注。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json delete /apps/annotations/{annotation_id}
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotations/{annotation_id}:
    delete:
      tags:
        - 标注管理
      summary: 删除标注
      description: 删除一个标注。
      operationId: deleteAnnotation
      parameters:
        - $ref: '#/components/parameters/AnnotationIdPathParam'
      responses:
        '204':
          description: 标注删除成功，无内容返回。
components:
  parameters:
    AnnotationIdPathParam:
      name: annotation_id
      in: path
      required: true
      description: 标注 ID。
      schema:
        type: string
        format: uuid
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 标注回复初始设置

> 启用或禁用标注回复设置，并配置嵌入模型。此接口异步执行。嵌入模型的提供商和模型名称可通过 v1/workspaces/current/models/model-types/text-embedding 接口获取（使用 Dataset API Token 鉴权）。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json post /apps/annotation-reply/{action}
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotation-reply/{action}:
    post:
      tags:
        - 标注管理
      summary: 标注回复初始设置
      description: >-
        启用或禁用标注回复设置，并配置嵌入模型。此接口异步执行。嵌入模型的提供商和模型名称可通过
        v1/workspaces/current/models/model-types/text-embedding 接口获取（使用 Dataset
        API Token 鉴权）。
      operationId: initialAnnotationReplySettings
      parameters:
        - $ref: '#/components/parameters/AnnotationActionPathParam'
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/InitialAnnotationReplySettingsRequest'
      responses:
        '200':
          description: 标注回复设置任务已启动。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AsyncJobResponse'
        '202':
          description: 标注回复设置任务已接受。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AsyncJobResponse'
components:
  parameters:
    AnnotationActionPathParam:
      name: action
      in: path
      required: true
      description: 动作，只能是 'enable' 或 'disable'。
      schema:
        type: string
        enum:
          - enable
          - disable
  schemas:
    InitialAnnotationReplySettingsRequest:
      type: object
      required:
        - score_threshold
      description: 标注回复初始设置请求体。
      properties:
        embedding_provider_name:
          type: string
          nullable: true
          description: （可选）指定的嵌入模型提供商名称。
        embedding_model_name:
          type: string
          nullable: true
          description: （可选）指定的嵌入模型名称。
        score_threshold:
          type: number
          format: float
          description: 相似度阈值。
    AsyncJobResponse:
      type: object
      description: 异步任务响应。
      properties:
        job_id:
          type: string
          format: uuid
          description: 任务 ID。
        job_status:
          type: string
          description: 任务状态。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````

> ## Documentation Index
> Fetch the complete documentation index at: https://docs.dify.ai/llms.txt
> Use this file to discover all available pages before exploring further.

# 标注回复初始设置

> 启用或禁用标注回复设置，并配置嵌入模型。此接口异步执行。嵌入模型的提供商和模型名称可通过 v1/workspaces/current/models/model-types/text-embedding 接口获取（使用 Dataset API Token 鉴权）。



## OpenAPI

````yaml zh/api-reference/openapi_completion.json post /apps/annotation-reply/{action}
openapi: 3.0.1
info:
  title: 文本生成型应用 API
  description: 文本生成应用无会话支持，适合用于翻译/文章写作/总结 AI 等等。
  version: 1.0.0
servers:
  - url: '{api_base_url}'
    description: API 的基础 URL。请将 {api_base_url} 替换为你的应用提供的实际 API 基础 URL。
    variables:
      api_base_url:
        default: https://api.dify.ai/v1
        description: 实际的 API 基础 URL
security:
  - ApiKeyAuth: []
tags:
  - name: 文本生成
    description: 与文本生成和完成相关的操作。
  - name: 文件管理
    description: 与文件上传和管理相关的操作。
  - name: 反馈
    description: 与用户反馈相关的操作。
  - name: 语音服务
    description: 与文本转语音相关的操作。
  - name: 应用设置
    description: 获取应用基本信息和参数配置的操作。
  - name: 标注管理
    description: 与标注（用于直接回复）相关的操作。
paths:
  /apps/annotation-reply/{action}:
    post:
      tags:
        - 标注管理
      summary: 标注回复初始设置
      description: >-
        启用或禁用标注回复设置，并配置嵌入模型。此接口异步执行。嵌入模型的提供商和模型名称可通过
        v1/workspaces/current/models/model-types/text-embedding 接口获取（使用 Dataset
        API Token 鉴权）。
      operationId: initialAnnotationReplySettings
      parameters:
        - $ref: '#/components/parameters/AnnotationActionPathParam'
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/InitialAnnotationReplySettingsRequest'
      responses:
        '200':
          description: 标注回复设置任务已启动。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AsyncJobResponse'
        '202':
          description: 标注回复设置任务已接受。
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/AsyncJobResponse'
components:
  parameters:
    AnnotationActionPathParam:
      name: action
      in: path
      required: true
      description: 动作，只能是 'enable' 或 'disable'。
      schema:
        type: string
        enum:
          - enable
          - disable
  schemas:
    InitialAnnotationReplySettingsRequest:
      type: object
      required:
        - score_threshold
      description: 标注回复初始设置请求体。
      properties:
        embedding_provider_name:
          type: string
          nullable: true
          description: （可选）指定的嵌入模型提供商名称。
        embedding_model_name:
          type: string
          nullable: true
          description: （可选）指定的嵌入模型名称。
        score_threshold:
          type: number
          format: float
          description: 相似度阈值。
    AsyncJobResponse:
      type: object
      description: 异步任务响应。
      properties:
        job_id:
          type: string
          format: uuid
          description: 任务 ID。
        job_status:
          type: string
          description: 任务状态。
  securitySchemes:
    ApiKeyAuth:
      type: http
      scheme: bearer
      bearerFormat: API_KEY
      description: >-
        API-Key 鉴权。所有 API 请求都应在 `Authorization` HTTP Header 中包含你的 API-Key，格式为
        `Bearer {API_KEY}`。**强烈建议开发者把 API-Key 放在后端存储，而非分享或者放在客户端存储，以免 API-Key
        泄露，导致财产损失。**

````