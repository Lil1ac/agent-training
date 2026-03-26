# MuXi GPU - Dify Model Plugin

沐曦算力专属 Dify 模型插件，通过 Gitee AI（模力方舟）平台接入沐曦 GPU 算力。

## 支持的模型类型

- LLM（大语言模型）
- Text Embedding（文本向量）
- Rerank（重排序）
- TTS（文本转语音）
- Speech2Text（语音转文本）

## 使用方式

1. 在 Dify 中安装本插件
2. 前往"设置 -> 模型供应商"，找到"沐曦算力"
3. 输入绑定了沐曦资源包的 Gitee AI 访问令牌（API Key）
4. 在应用中选择沐曦模型使用

## 更新模型列表

运行以下命令从 Gitee AI API 自动刷新预定义模型：

```bash
python generate_models.py
```

## API Key 获取

前往 https://ai.gitee.com/dashboard/settings/tokens 创建访问令牌，绑定沐曦资源包后即可使用。
