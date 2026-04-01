# MuXi GPU - Dify Model Plugin

MuXi model plugin for Dify, powered by Gitee AI.

## Capabilities

- LLM
- Text Embedding
- Rerank
- TTS
- Speech2Text

## Note About Text-to-Image

Text-to-image tools are split into a separate plugin due to Plugin Daemon category constraints:
- Model plugin: `muxi`
- Tool plugin: `muxi-image-tool`

## How to Use

1. Install this model plugin in Dify.
2. Go to model providers and configure MuXi `api_key`.
3. Select MuXi models in your apps/workflows.

## Refresh Model List

```bash
python generate_models.py
```

## API Key

Create API key at:
- https://ai.gitee.com/dashboard/settings/tokens
